package net.lifeupapp.app.ui.page.achievement

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import net.lifeupapp.app.base.OkHttpClientHolder
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import net.lifeupapp.app.ui.page.status.request
import net.lifeupapp.app.ui.view.PageState
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.page.status.GrowthStore
import net.lifeupapp.app.ui.page.status.ItemLine

internal fun List<AchievementCategory>.userLists() = filter {
    it.id != null && it.type == AchievementCategory.AchievementType.USER.type
}

internal enum class UnlockMode { MANUAL, AUTOMATIC, UNKNOWN }

// The category endpoint has no unlock-mode metadata. Probe composed rows only, once per refresh.
internal class UnlockModes(
    private val load: suspend (Long) -> List<AchievementCondition> = ApiServiceImpl::getAchievementConditions,
) {
    private val permits = Semaphore(3)
    private val modes = mutableStateMapOf<Long, UnlockMode>()
    operator fun get(id: Long) = modes[id]

    fun record(id: Long, conditions: List<AchievementCondition>?) {
        modes[id] = when {
            conditions == null -> UnlockMode.UNKNOWN
            conditions.isEmpty() -> UnlockMode.MANUAL
            else -> UnlockMode.AUTOMATIC
        }
    }
    suspend fun resolve(item: Achievement) {
        val id = item.id?.takeIf { it > 0 } ?: return
        if (!item.isNormalAchievement() || item.forDisplay().secretMasked == true || id in modes) return
        permits.withPermit {
            if (id in modes) return@withPermit
            val conditions = request { load(id) }.getOrNull()
            if (id !in modes) record(id, conditions)
        }
    }
}

internal class AchievementStore(private val scope: CoroutineScope, global: AppStoreImpl) :
    GrowthStore<AchievementStore.State>(scope, global) {
    data class State(
        val categories: List<AchievementCategory>,
        val current: AchievementCategory?,
        val achievements: List<Achievement>,
        val modes: UnlockModes = UnlockModes(),
        val session: Long = OkHttpClientHolder.generation,
    ) {
        // Compose can retain an equal row from the previous refresh.
        private fun resolve(item: Achievement): Achievement? = achievements.singleOrNull { it.id == item.id }
            ?.takeIf { it.categoryId == current?.id && it == item }

        fun claimTarget(item: Achievement) = resolve(item)?.takeIf { it.canClaim() }

        fun manualTarget(item: Achievement): Long? {
            val row = resolve(item) ?: return null
            val id = row.id ?: return null
            return id.takeIf { row.canComplete(modes[id]) }
        }

        suspend fun stillManual(
            id: Long,
            conditions: suspend (Long) -> List<AchievementCondition> = ApiServiceImpl::getAchievementConditions,
            load: suspend (Long) -> List<Achievement> = ApiServiceImpl::getAchievement,
            generation: () -> Long = { OkHttpClientHolder.generation },
        ): Boolean {
            val category = current?.id ?: return false
            if (session != generation()) return false
            // Hidden and deleted rows also return empty conditions. Check visibility last.
            if (request { conditions(id) }.getOrNull()?.isEmpty() != true || session != generation()) return false
            val row = request { load(category) }.getOrNull()?.singleOrNull { it.id == id } ?: return false
            return session == generation() && row.categoryId == category && row.canComplete(UnlockMode.MANUAL)
        }
    }

    private var checking by mutableStateOf(false)
    val writing get() = checking || actions.busy

    private var category: Long? = null
    val claims = AchievementClaims(scope) {
        global.refreshRewards()
        reload()
    }

    fun claim(claimOnly: Boolean, single: Achievement? = null) {
        val current = data ?: return
        if (writing || claims.busy || state != PageState.Content) return
        if (current.session != OkHttpClientHolder.generation) return reload()
        val targets = if (single == null) current.achievements else listOf(current.claimTarget(single) ?: return)
        actions.clear()
        claims.collect(current.current?.id ?: return, targets, claimOnly)
    }

    fun complete(item: Achievement) {
        val current = data ?: return
        if (writing || claims.busy || state != PageState.Content) return
        val id = current.manualTarget(item) ?: return
        claims.clear()
        actions.clear()
        checking = true
        scope.launch {
            try {
                val eligible = current.stillManual(id)
                currentCoroutineContext().ensureActive()
                if (data !== current || state != PageState.Content) return@launch
                if (!eligible || current.session != OkHttpClientHolder.generation || current.manualTarget(item) != id) {
                    reload()
                    return@launch
                }
                actions.send("complete_achievement", listOf("id" to id.toString()))
            } finally {
                checking = false
            }
        }
    }

    init { reload() }

    fun select(id: Long) {
        if (writing || claims.busy) return
        claims.clear()
        category = id
        reload()
    }

    override suspend fun load(): State {
        val session = OkHttpClientHolder.generation
        val categories = ApiServiceImpl.getAchievementCategories().userLists()
        val current = categories.find { it.id == category } ?: categories.firstOrNull()
        val items = current?.id?.let { ApiServiceImpl.getAchievement(it) }.orEmpty()
        return State(categories, current, items.filter { it.categoryId == current?.id }.map {
            val row = it.forDisplay()
            if (row.iconUri.isBlank()) row else row.copy(iconUri = ApiServiceImpl.getIconUrl(row.iconUri))
        }, session = session)
    }
}

internal enum class Relation { TASK, ITEM, SKILL, NONE }

internal fun Achievement.forDisplay(): Achievement {
    if (secretMasked != true && !(secret == true && status == 0)) return this
    return copy(name = "???", desc = "", iconUri = "", progress = 0, exp = 0, coin = 0, coinVariable = 0,
        items = emptyList(), itemId = null, itemAmount = null, skills = null, autoUseItem = null, writeFeeling = null,
        unlockedTime = null, secretMasked = true, unclaimedCount = 0)
}

internal data class ConditionRow(
    val type: Int = 0, val related: Long? = null, val target: String = "1", val id: Long? = null
) {
    val relation get() = when (type) {
        0, 1, 9, 18, 500, 509, 510, 517, 523 -> Relation.TASK
        10, 11, 12, 15, 16, 17, in 504..508, 521, 522 -> Relation.ITEM
        13, 501 -> Relation.SKILL
        else -> Relation.NONE
    }
    // Android divides by the target for repeat conditions using ACCUMULATE.
    val zeroAccumulateTarget get() = type in 500..515 && target.toIntOrNull() == 0
    val validTarget get() = target.toIntOrNull() != null && !zeroAccumulateTarget
    val valid get() = type in conditionLabels && validTarget &&
        (relation == Relation.NONE || (related ?: 0) > 0)
}

// 旧手机缺少 skills 时继续使用保留或替换。只有已知的原始选择被清空时才发送清空指令。
internal fun achievementSkillParams(
    exp: Int, selection: Set<Long>?, original: Set<Long>? = null, originalExp: Int? = null
): List<Pair<String, String>>? {
    if (exp > 0 && selection?.isEmpty() == true && (original != selection || originalExp != exp)) return null
    if (original != null && selection == original) return emptyList()
    if (!original.isNullOrEmpty() && selection?.isEmpty() == true) return listOf("skills" to "[]")
    if (exp <= 0 || selection == null) return emptyList()
    if (selection.isEmpty()) return null
    return selection.map { "skills" to it.toString() }
}

internal fun AchievementCondition.toRow() = ConditionRow(type, relatedId.takeIf { it > 0 }, target.toString(), id)

internal fun List<ConditionRow>.conditionJson(byId: Boolean = false) = buildJsonArray {
    for (row in this@conditionJson) {
        require(row.valid)
        addJsonObject {
            if (byId && row.id != null) put("id", row.id)
            put("type", row.type)
            put("target", row.target.toInt())
            if (row.relation != Relation.NONE) put("related_id", requireNotNull(row.related))
        }
    }
}.toString()

internal fun Achievement.rewardLines(): List<ItemLine> =
    items?.takeIf { it.isNotEmpty() }?.map { ItemLine(it.itemId, it.itemCount.toString()) }
        ?: itemId?.takeIf { it > 0 }?.let {
            listOf(ItemLine(it, (itemAmount ?: 1).toString()))
        }.orEmpty()
