package net.lifeupapp.app.ui.component

import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.page.list.taskResult
import net.lifeupapp.app.ui.page.list.add.TaskDraft

// Items are page-scoped. Attributes are shared with the sidebar across the active phone session.
@Stable
internal class RewardCatalog(
    private val scope: CoroutineScope,
    fetchSkills: suspend () -> List<Skill> = ApiServiceImpl::getSkills,
    private val fetchItems: suspend () -> List<ShopItem> = ApiServiceImpl::getAllItems,
    private val directory: SkillDirectory = SkillDirectory(scope, fetchSkills),
) {
    val skills get() = directory.byId
    val skillLabels get() = directory.labels
    var items by mutableStateOf<Map<Long, ShopItem>>(emptyMap())
        private set
    var itemsLoaded by mutableStateOf(false)
        private set
    private var usesSkills by mutableStateOf(false)
    val skillError get() = usesSkills && directory.failed
    var itemError by mutableStateOf(false)
        private set
    private var itemLoad: Job? = null

    fun request(needSkills: Boolean, needItems: Boolean, refresh: Boolean = false) {
        if (needSkills) {
            usesSkills = true
            directory.request(refresh)
        }
        if (needItems && (itemLoad == null || refresh && itemLoad?.isActive != true)) {
            itemLoad = scope.launch {
                itemError = false
                taskResult { fetchItems() }.onSuccess { list ->
                    items = list.mapNotNull { item ->
                        item.id?.let { it to item.copy(icon = ApiServiceImpl.getIconUrl(item.icon)) }
                    }.toMap()
                    itemsLoaded = true
                }.onFailure { itemError = true }
            }
        }
    }

    private fun itemMatches(reward: RewardItem, query: String) =
        items[reward.itemId]?.name?.contains(query, ignoreCase = true) == true

    fun matches(rewards: Rewards, query: String): Boolean =
        (rewards.exp != 0 && rewards.skillIds.any { skillLabels[it]?.name?.contains(query, ignoreCase = true) == true }) ||
            rewards.items.any { itemMatches(it, query) }

    fun matches(task: Task, query: String): Boolean =
        matches(task.rewards(), query) || childMatches(task, query)

    fun matchesChild(task: Task, sub: SubTask, query: String): Boolean =
        query.isNotEmpty() && (sub.todo.contains(query, ignoreCase = true) || matches(sub.rewards(task), query))

    fun childMatches(task: Task, query: String): Boolean = task.subTasks.any { matchesChild(task, it, query) }

    fun refresh() = request(usesSkills, itemLoad != null, refresh = true)
    fun retry() = request(skillError, itemError, refresh = true)
}

@Composable
internal fun rememberRewardCatalog(needSkills: Boolean = false, needItems: Boolean = false): RewardCatalog {
    val scope = rememberCoroutineScope()
    val directory = AppStore.current.skillDirectory
    val catalog = remember(directory, OkHttpClientHolder.generation) { RewardCatalog(scope, directory = directory) }
    LaunchedEffect(catalog, needSkills, needItems) { catalog.request(needSkills, needItems) }
    return catalog
}

internal fun Task.rewardItems(): List<RewardItem> = items.ifEmpty {
    if (itemId > 0) listOf(RewardItem(itemId, itemAmount.coerceAtLeast(1))) else emptyList()
}

internal data class Rewards(
    val exp: Int,
    val skillIds: List<Long>,
    val coins: Long,
    val variable: Long,
    val items: List<RewardItem>,
) {
    val empty get() = exp == 0 && coins == 0L && variable == 0L && items.isEmpty()
    val coinLabel get() = if (variable == 0L) coins.toString() else "$coins–${coins + variable}"
}

internal fun Task.rewards() = Rewards(exp, skillIds, coin, coinVariable, rewardItems())

// Android settles a child's own amount, against the parent's attributes. Child coins are fixed.
internal fun SubTask.rewards(parent: Task) =
    Rewards(exp, parent.skillIds, coin ?: 0L, 0L, items)

internal fun Achievement.rewards() = Rewards(exp, skills.orEmpty(), coin, coinVariable, items.orEmpty().ifEmpty {
    itemId?.takeIf { it > 0 }?.let { listOf(RewardItem(it, (itemAmount ?: 1).coerceAtLeast(1))) }.orEmpty()
})

internal fun TaskDraft.rewardPreview(): Rewards {
    val base = coins.toLongOrNull() ?: 0
    val experience = if (skills.isEmpty()) 0 else exp.toIntOrNull()?.takeIf { it > 0 } ?: 0
    return Rewards(experience, skills.toList(), base,
        (max.toLongOrNull() ?: base) - base, rewards.mapNotNull { reward ->
            reward.amount.toIntOrNull()?.takeIf { it > 0 }?.let { RewardItem(reward.id, it) }
        })
}
