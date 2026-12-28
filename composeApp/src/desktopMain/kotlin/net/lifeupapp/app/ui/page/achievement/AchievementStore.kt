package net.lifeupapp.app.ui.page.achievement

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.page.status.GrowthStore
import net.lifeupapp.app.ui.page.status.ItemLine

internal class AchievementStore(scope: CoroutineScope, global: AppStoreImpl) :
    GrowthStore<AchievementStore.State>(scope, global) {
    data class State(
        val categories: List<AchievementCategory>,
        val current: AchievementCategory?,
        val achievements: List<Achievement>,
    )

    private var category: Long? = null
    val claims = AchievementClaims(scope) {
        global.refreshRewards()
        reload()
    }

    fun claimAll(claimOnly: Boolean) {
        val current = data ?: return
        if (actions.busy || claims.busy || state != net.lifeupapp.app.ui.view.PageState.Content) return
        actions.clear()
        claims.collect(current.current?.id ?: return, current.achievements, claimOnly)
    }

    init { reload() }

    fun select(id: Long) {
        if (claims.busy) return
        claims.clear()
        category = id
        reload()
    }

    override suspend fun load(): State {
        val categories = ApiServiceImpl.getAchievementCategories()
            .filter { it.id != null }
            .sortedBy { it.type }
        val current = categories.find { it.id == category } ?: categories.firstOrNull()
        val items = current?.id?.let { ApiServiceImpl.getAchievement(it) }.orEmpty()
        return State(categories, current, items.map {
            val row = it.forDisplay()
            if (row.iconUri.isBlank()) row else row.copy(iconUri = ApiServiceImpl.getIconUrl(row.iconUri))
        })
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
