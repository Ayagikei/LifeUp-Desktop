package net.lifeupapp.app.ui.page.template

import kotlinx.coroutines.*
import java.time.*
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import net.lifeupapp.app.ui.text.DesktopLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.TaskCategory
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.list.add.ItemAmount
import net.lifeupapp.app.ui.page.list.add.TaskDraft
import net.lifeupapp.app.ui.page.list.add.realDate
import net.lifeupapp.app.ui.view.PageState

@Serializable
internal data class TaskTemplate(
    val id: Long,
    val name: String,
    val template: TemplateData? = null,
    val todo: String = "",
    val notes: String = "",
) {
    fun draft(): TaskDraft {
        val data = template ?: return TaskDraft(name = todo, notes = notes)
        val type = data.taskType
        val configured = data.coinData?.takeUnless { it.unset == true }
        val coins = configured?.autoSumResult ?: configured?.coinNumber ?: 0L
        val variable = if (configured?.autoSumResult != null) 0L else configured?.coinVariable ?: 0L
        val rewards = data.shopItemRewards?.takeIf { it.isNotEmpty() } ?: listOfNotNull(data.shopItemReward)
        val days = data.ignoreDays?.takeIf { it.size == 8 }
        return TaskDraft(
            name = data.input?.contentText ?: todo,
            notes = data.input?.remarkText ?: notes,
            words = data.words.orEmpty(),
            category = data.categoryData?.id?.takeIf { it >= 0 },
            importance = data.importanceLevel,
            difficulty = data.difficultyLevel,
            frequency = data.frequency ?: 0,
            days = if (days == null) emptySet() else (1..7).filter { days[it] == 0 }.toSet(),
            skills = data.selectedSkillIds.orEmpty().toSet(),
            exp = (data.expData?.value ?: 0).toString(),
            coins = coins.toString(),
            templateAutoCoins = configured?.autoSumResult != null,
            scaleItems = type?.isAffectShopReward == true,
            proportional = type?.enableProportionalSettlement == true,
            max = if (variable == 0L) "" else (coins + variable).toString(),
            rewards = rewards.map { ItemAmount(it.itemId, it.amount.toString()) },
            deadline = data.deadline?.takeIf { it.isNoDeadline != true }?.date?.realDate(),
            type = when {
                type?.timed == true -> 4
                type?.normal == true -> 0
                type?.penalty == true -> 2
                type?.targetTimes != null -> 1
                type?.normal == false -> 3
                else -> 0
            },
            target = (type?.targetTimes ?: type?.expectedFocusMinutes)?.toString().orEmpty(),
            end = data.repeatEnd?.endDateMillis?.realDate(),
            cycles = data.repeatEnd?.targetTimes?.toString().orEmpty(),
            freezeAtEnd = data.repeatEnd?.behavior == 1,
        )
    }
}

@Serializable
internal data class TemplateData(
    val input: Input? = null, val categoryData: Category? = null,
    val importanceLevel: Int? = null, val difficultyLevel: Int? = null,
    val frequency: Int? = null, val ignoreDays: List<Int>? = null, val words: String? = null,
    val selectedSkillIds: List<Long>? = null, val coinData: Coin? = null, val expData: Exp? = null,
    val taskType: Type? = null, val deadline: Deadline? = null, val repeatEnd: End? = null,
    val remindTime: Reminder? = null, val startTime: Start? = null,
    val shopItemReward: Item? = null, val shopItemRewards: List<Item>? = null,
) {
    @Serializable data class Input(val contentText: String? = null, val remarkText: String? = null)
    @Serializable data class Category(val id: Long? = null)
    @Serializable data class Coin(
        val coinNumber: Long? = null, val coinVariable: Long? = null,
        val unset: Boolean? = null, val autoSumResult: Long? = null,
    )
    @Serializable data class Exp(val value: Int? = null)
    @Serializable data class Type(
        val normal: Boolean? = null, val penalty: Boolean? = null, val timed: Boolean? = null,
        val targetTimes: Int? = null, val expectedFocusMinutes: Int? = null,
        val isAffectShopReward: Boolean? = null, val enableProportionalSettlement: Boolean? = null
    )
    @Serializable data class Deadline(val date: Long? = null, val isNoDeadline: Boolean? = null)
    @Serializable data class Start(val isDefaultStartTime: Boolean? = null, val isAtTheDeadline: Boolean? = null)
    @Serializable data class Reminder(
        val time: Long? = null, val isNoRemind: Boolean? = null,
        val beforeStartTime: Boolean? = null, val beforeDeadline: Boolean? = null,
    )
    @Serializable data class End(val targetTimes: Int? = null, val endDateMillis: Long? = null, val behavior: Int? = null)
    @Serializable data class Item(val itemId: Long, val amount: Int = 1)
}

// Only resolve relative deadlines when the user actually opens the creation form.
// Cloud does not expose the phone's week-start preference. Use the host region, not the UI language.
internal fun TaskTemplate.forCreation(
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
    weekStart: DayOfWeek = WeekFields.of(DesktopLanguage.systemLocale).firstDayOfWeek,
): TaskDraft {
    val original = draft()
    if (template == null || template.deadline?.isNoDeadline == true) return original
    val day = when (original.frequency) {
        1 -> today
        7 -> today.with(TemporalAdjusters.nextOrSame(weekStart.minus(1)))
        -4 -> today.with(TemporalAdjusters.lastDayOfMonth())
        -5 -> today.with(TemporalAdjusters.lastDayOfYear())
        else -> return original
    }
    return original.copy(deadline = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)
}

internal class TemplateStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    data class State(
        val pageState: PageState = PageState.Loading,
        val items: List<TaskTemplate> = emptyList(),
        val categories: List<TaskCategory> = emptyList(),
        val loading: Boolean = false,
    )

    val state = MutableStateFlow(State())
    val action = TaskAction(scope)
    init { onRefresh() }

    fun onRefresh() {
        if (state.value.loading) return
        state.value = state.value.copy(loading = true)
        scope.launch {
            while (!globalStore.isReadyToCall) delay(500)
            taskResult {
                val result = taskRequest("task_template", listOf("method" to "list"))
                val raw = result.rawData.getValue("templates")
                val templates = withContext(Dispatchers.Default) {
                    json.decodeFromString<List<TaskTemplate>>(if (raw is JsonPrimitive) raw.content else raw.toString())
                }
                val categories = ApiServiceImpl.getTaskCategories().dataOrThrow()
                    .filter { it.canHoldTasks() && it.isNotArchived() }
                State(PageState.Content, templates, categories)
            }.onSuccess { state.value = it }.onFailure {
                state.value = State(pageState = PageState.Error(it.message.orEmpty()))
            }
        }
    }

    fun change(fields: List<Pair<String, String>>, done: () -> Unit) {
        action.submit("task_template", fields, Res.string.taskx_saved) {
            done()
            onRefresh()
        }
    }
}
