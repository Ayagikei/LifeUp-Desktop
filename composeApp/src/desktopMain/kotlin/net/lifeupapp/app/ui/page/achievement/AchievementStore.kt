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

    fun claimAll() {
        val current = data ?: return
        if (actions.busy || claims.busy || state != net.lifeupapp.app.ui.view.PageState.Content) return
        actions.clear()
        claims.collect(current.current?.id ?: return, current.achievements)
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
            if (it.iconUri.isBlank()) it else it.copy(iconUri = ApiServiceImpl.getIconUrl(it.iconUri))
        })
    }
}

internal enum class Relation { TASK, ITEM, SKILL, NONE }

internal data class ConditionRow(val type: Int = 0, val related: Long? = null, val target: String = "1") {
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

// null preserves the phone's existing selection, which the list API does not expose.
internal fun achievementSkillParams(exp: Int, selection: Set<Long>?): List<Pair<String, String>>? {
    if (exp <= 0 || selection == null) return emptyList()
    if (selection.isEmpty()) return null
    return selection.map { "skills" to it.toString() }
}

internal fun AchievementCondition.toRow() = ConditionRow(type, relatedId.takeIf { it > 0 }, target.toString())

internal fun List<ConditionRow>.conditionJson() = buildJsonArray {
    for (row in this@conditionJson) {
        require(row.valid)
        addJsonObject {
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
