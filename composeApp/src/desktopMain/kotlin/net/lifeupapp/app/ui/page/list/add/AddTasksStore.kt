package net.lifeupapp.app.ui.page.list.add

import net.lifeupapp.app.ui.component.rewardItems
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Task
import org.jetbrains.compose.resources.StringResource
import java.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.LocalTime
import java.time.ZoneId
import net.lifeupapp.app.ui.component.pickerDay
import net.lifeupapp.app.ui.component.pickerMillis
import java.time.format.DateTimeFormatter

internal fun Long.realDate() = takeIf { it > 0 && it != Long.MAX_VALUE }

internal fun localDateTime(value: Long, zone: ZoneId = ZoneId.systemDefault()) =
    Instant.ofEpochMilli(value).atZone(zone).toLocalDateTime()

internal fun pickerDate(value: Long, zone: ZoneId = ZoneId.systemDefault()) =
    localDateTime(value, zone).toLocalDate().pickerMillis()

internal fun selectedTime(utcDay: Long, time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Long? {
    val local = pickerDay(utcDay).atTime(time)
    val instant = local.atZone(zone)
    return instant.takeIf { it.toLocalDateTime() == local }?.toInstant()?.toEpochMilli()
}

internal fun formatTime(value: Long) =
    localDateTime(value).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

internal data class ItemAmount(val id: Long, val amount: String = "1")

internal data class TaskDraft(
    val category: Long? = null,
    val name: String = "",
    val notes: String = "",
    val words: String = "",
    val frequency: Int = 0,
    val days: Set<Int> = emptySet(),
    val deadline: Long? = null,
    val start: Long? = null,
    val reminder: Long? = null,
    val skills: Set<Long> = emptySet(),
    val exp: String = "0",
    val coins: String = "0",
    val max: String = "",
    val rewards: List<ItemAmount> = emptyList(),
    val importance: Int? = null,
    val difficulty: Int? = null,
    val type: Int = 0,
    val target: String = "",
    val scaleItems: Boolean = false,
    val proportional: Boolean = false,
    val templateAutoCoins: Boolean = false,
    val cycles: String = "",
    val end: Long? = null,
    val freezeAtEnd: Boolean = false,
    val picture: String = "",
    val localPicture: Boolean = false,
    val opacity: Float = 1f,
    val outline: Boolean = false,
    val lightNotes: Boolean = false,
) {
    val canEnd get() = frequency !in listOf(0, -1, -3)
    val hasEnd get() = canEnd && (end != null || cycles.isNotEmpty())
    private val weekdays get() = if (frequency == 1 && days.size < 7) days else emptySet()

    fun rewardIssue(old: TaskDraft?): StringResource? {
        val min = coins.toIntOrNull()
        val upper = if (max.isEmpty()) min else max.toIntOrNull()
        return when {
            (coins != old?.coins || max != old.max) &&
                (min == null || upper == null || min < 0 || upper < min) -> Res.string.taskx_coin_error
            exp != old?.exp && (exp.toIntOrNull() ?: -1) < 0 -> Res.string.taskx_exp_error
            rewards != old?.rewards && rewards.any { (it.amount.toIntOrNull() ?: 0) !in 1..999999999 } ->
                Res.string.taskx_item_error
            else -> null
        }
    }

    fun issue(old: TaskDraft?): StringResource? {
        val invalidReward = rewardIssue(old)
        return when {
            (picture.isEmpty() && !old?.picture.isNullOrEmpty()) ||
                (picture.isNotEmpty() && (picture.any { it.isWhitespace() || it.isISOControl() } ||
                    picture.toHttpUrlOrNull() == null)) -> Res.string.desk_bad_url
            name.isBlank() -> Res.string.taskx_need_name
            invalidReward != null -> invalidReward
            (start != old?.start || deadline != old?.deadline) &&
                deadline != null && start != null && deadline < start -> Res.string.taskx_date_error
            type in listOf(1, 4) && (target.toIntOrNull() ?: 0) <= 0 -> Res.string.taskx_target_error
            canEnd && cycles.isNotEmpty() && (cycles.toIntOrNull() ?: 0) <= 0 -> Res.string.taskx_cycles_error
            else -> null
        }
    }

    // Omitted fields retain the Android value, including settings absent in older Cloud responses.
    fun params(old: TaskDraft? = null): List<Pair<String, String>> = buildList {
        fun field(key: String, value: Any?, previous: Any?) {
            if (value != null && value != previous) add(key to value.toString())
        }
        field("todo", name, old?.name)
        field("notes", notes, old?.notes)
        field("words", words, old?.words)
        if (picture.isNotEmpty() || localPicture) {
            if (picture.isNotEmpty()) field("background_url", picture, old?.picture)
            field("background_alpha", opacity, old?.opacity)
            field("enable_outline", outline, old?.outline)
            field("use_light_remark_text_color", lightNotes, old?.lightNotes)
        }
        field("category", category, old?.category)
        field("importance", importance, old?.importance)
        field("difficulty", difficulty, old?.difficulty)
        field("frequency", frequency, old?.frequency)
        if (frequency == 1 && weekdays != old?.weekdays.orEmpty()) {
            add("weekdays" to weekdays.sorted().joinToString(",").ifEmpty { "none" })
        }
        if (old == null || deadline != old.deadline) {
            if (deadline == null) add("no_deadline" to "true") else add("deadline" to deadline.toString())
        }
        field("start_time", start, old?.start)
        field("remind_time", reminder, old?.reminder)
        field("exp", exp, old?.exp)
        if (coins != old?.coins || max != old.max) {
            add("coin" to coins)
            add("coin_var" to (max.ifEmpty { coins }.toInt() - coins.toInt()).toString())
        }
        if (skills != old?.skills.orEmpty()) {
            if (skills.isEmpty()) add("skills" to "")
            skills.forEach { add("skills" to it.toString()) }
        }
        if (rewards != old?.rewards.orEmpty()) {
            add("items" to rewards.joinToString(",", "[", "]") {
                """{"item_id":${it.id},"amount":${it.amount.toInt()}}"""
            })
        }
        if (type != old?.type && type != 0) add("task_type" to type.toString())
        if (type == 1) {
            field("target_times", target, old?.target)
            if (old == null) {
                if (scaleItems) add("is_affect_shop_reward" to "true")
                if (proportional) add("enable_proportional_settlement" to "true")
            }
        }
        if (type == 4) field("expected_focus_minutes", target, old?.target)
        // edit_task ignores zero targets. Only a positive count or date replaces the old rule.
        if (hasEnd && (cycles != old?.cycles.orEmpty() || end != old?.end || freezeAtEnd != (old?.freezeAtEnd == true))) {
            if (end != null) add("repeat_end_date" to end.toString())
            else add("repeat_target_times" to cycles)
            add("repeat_end_behavior" to if (freezeAtEnd) "1" else "0")
        }
    }
}

internal fun Task.draft() = TaskDraft(
    name = name,
    picture = background?.url?.takeIf { it.toHttpUrlOrNull() != null }.orEmpty(),
    localPicture = background != null && background.url.toHttpUrlOrNull() == null,
    opacity = background?.alpha ?: 1f,
    outline = background?.enableOutline ?: false,
    lightNotes = background?.useLightRemarkTextColor ?: false,
    notes = notes,
    words = words,
    frequency = schemeFrequency ?: frequency,
    category = categoryId.takeIf { it >= 0 },
    days = weekdays.split(",").mapNotNull { it.toIntOrNull() }.toSet(),
    deadline = deadline.realDate(),
    reminder = remindTime.realDate(),
    start = startTime.realDate(),
    skills = skillIds.toSet(),
    coins = coin.toString(),
    max = if (coinVariable == 0L) "" else (coin + coinVariable).toString(),
    exp = exp.toString(),
    rewards = rewardItems().map { ItemAmount(it.itemId, it.itemCount.toString()) },
    importance = importance,
    difficulty = difficulty,
    type = if (countProgress == null) 0 else 1,
    target = countProgress?.targetCount?.toString().orEmpty(),
    cycles = repeatEndCondition?.targetCycleCount?.toString().orEmpty(),
    end = repeatEndCondition?.endDateMillis?.realDate(),
    freezeAtEnd = repeatEndCondition?.behavior.equals("freeze", ignoreCase = true),
)
