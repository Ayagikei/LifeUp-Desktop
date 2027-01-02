package net.lifeupapp.app.ui.page.pomodoro

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import net.lifeupapp.app.datasource.data.PomodoroRecord
import java.util.Locale

internal typealias Reply = Map<String, JsonElement>
internal typealias Arguments = List<Pair<String, String>>
internal fun Reply.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

internal enum class TimerMode(val token: String) { DOWN("countdown"), UP("count_up") }
internal enum class Stage(val token: String) { WORK("work"), SHORT("short_break"), LONG("long_break") }
internal enum class RunState(val token: String) { RUNNING("running"), PAUSED("paused"), STOPPED("stopped") }

internal data class PhoneTimer(
    val down: RunState,
    val up: RunState,
    val stage: Stage,
    val remaining: Long?,
    val total: Long?,
    val elapsed: Long?,
    val taskId: Long?,
    val background: Boolean?,
    val phoneMode: TimerMode? = null,
    val sessionId: String? = null,
    val countUpSessionId: String? = null,
    val phase: String? = null,
    val launchFieldsPresent: Boolean = false,
) {
    val taskLocked get() = down == RunState.RUNNING && stage == Stage.WORK
    fun session(mode: TimerMode) = if (mode == TimerMode.UP) countUpSessionId else sessionId
    fun state(mode: TimerMode) = if (mode == TimerMode.DOWN) down else up
    val running get() = TimerMode.entries.firstOrNull { state(it) == RunState.RUNNING }

    // Follow new phone sessions without bouncing back on every two-second status poll.
    fun displayMode(previous: PhoneTimer?, selected: TimerMode?): TimerMode {
        val active = running
        if (active != null && (active != previous?.running || selected == null)) return active
        if (selected != null) return selected
        return TimerMode.entries.singleOrNull { state(it) == RunState.PAUSED } ?: phoneMode ?: TimerMode.DOWN
    }

    fun allowsCommand(shown: PhoneTimer, selected: TimerMode, mode: TimerMode, action: String): Boolean {
        if (selected != mode || TimerMode.entries.any { it != mode && state(it) == RunState.RUNNING }) return false
        if (state(mode) != shown.state(mode) || taskId != shown.taskId) return false
        if (session(mode) != shown.session(mode) || mode == TimerMode.DOWN && stage != shown.stage) return false
        return when (action) {
            "start" -> running == null && down == shown.down && up == shown.up && stage == shown.stage &&
                sessionId == shown.sessionId && countUpSessionId == shown.countUpSessionId &&
                phase == shown.phase && phoneMode == shown.phoneMode
            "pause" -> state(mode) == RunState.RUNNING
            "skip" -> mode == TimerMode.DOWN
            "complete" -> mode == TimerMode.UP && up != RunState.STOPPED
            "abandon" -> state(mode) != RunState.STOPPED
            "select_task" -> !taskLocked
            else -> false
        }
    }

    companion object {
        fun parse(reply: Reply): PhoneTimer? {
            val countdownId = reply["countdown_session_id"] as? JsonPrimitive
            val mode = TimerMode.entries.find { it.token == reply.text("mode") }
            return PhoneTimer(
                RunState.entries.find { it.token == reply.text("countdown_state") } ?: return null,
                RunState.entries.find { it.token == reply.text("count_up_state") } ?: return null,
                Stage.entries.find { it.token == reply.text("countdown_stage") } ?: return null,
                reply.text("countdown_remaining_millis")?.toLongOrNull(),
                reply.text("countdown_total_millis")?.toLongOrNull(),
                reply.text("count_up_elapsed_millis")?.toLongOrNull(),
                reply.text("selected_task_id")?.toLongOrNull()?.takeIf { it > 0 },
                reply.text("can_start_in_background")?.toBooleanStrictOrNull(),
                mode,
                // Legacy Cloud can stringify a null Bundle value.
                reply.text("countdown_session_id")?.takeUnless { it == "null" },
                reply.text("count_up_session_id"),
                reply.text("countdown_phase"),
                // Legacy/partial status is displayable, but not evidence that the phone is idle.
                reply.text("selected_task_id")?.toLongOrNull()?.let { it >= 0 } == true &&
                    (countdownId == JsonNull || countdownId?.isString == true) &&
                    (reply["count_up_session_id"] as? JsonPrimitive)?.isString == true &&
                    ("state" !in reply || reply.text("state") == reply.text("${mode?.token}_state")),
            )
        }
    }
}

internal fun timerArgs(action: String, mode: TimerMode, stage: Stage? = null, reward: Boolean? = null): Arguments {
    require(action in setOf("start", "pause", "abandon", "complete", "skip"))
    require(stage == null || action == "start" && mode == TimerMode.DOWN)
    require(action != "skip" || mode == TimerMode.DOWN)
    require(action != "complete" || mode == TimerMode.UP)
    require((action == "complete") == (reward != null))
    return buildList {
        add("action" to action)
        add("mode" to mode.token)
        stage?.let { add("stage" to it.token) }
        reward?.let { add("receive_reward" to it.toString()) }
    }
}

internal const val RECORD_KEY = "pomodoro.client_record_id"

internal fun PhoneTimer.guard(args: Arguments, mode: TimerMode, capabilities: Set<String>): Arguments? {
    if ("pomodoro.expected_session_id" !in capabilities) return args
    // An idle countdown has no session ID. Never infer one for a paused or running timer.
    val session = session(mode) ?: if (mode == TimerMode.DOWN && down == RunState.STOPPED) "idle" else return null
    val modeArg = if (args.any { it.first == "mode" }) emptyList() else listOf("mode" to mode.token)
    return args + modeArg + ("expected_session_id" to session)
}

internal fun Reply.confirmsRecord(taskId: Long?): Boolean =
    (text("record_id")?.toLongOrNull() ?: 0L) > 0L &&
        text("task_id")?.toLongOrNull() == (taskId ?: 0L) &&
        text("duplicate")?.toBooleanStrictOrNull() != null

internal fun linkArgs(recordId: Long?, taskId: Long?): Arguments? {
    if (recordId == null || recordId <= 0 || taskId != null && taskId <= 0) return null
    return listOf(
        "edit_item_id" to recordId.toString(),
        "link_only" to "true",
        if (taskId == null) "clear_task" to "true" else "task_id" to taskId.toString(),
    )
}

internal fun selectionArgs(id: Long?): Arguments {
    require(id == null || id > 0)
    return listOf("action" to "select_task", if (id == null) "clear_task" to "true" else "task_id" to id.toString())
}

internal fun durationText(ms: Long?): String {
    if (ms == null || ms < 0) return "—"
    return "%d:%02d".format(Locale.ROOT, ms / 60000, ms / 1000 % 60)
}

internal fun durationMillis(minutes: String, seconds: String): Long? {
    val min = minutes.toLongOrNull()?.takeIf { it >= 0 } ?: return null
    val sec = seconds.toLongOrNull()?.takeIf { it in 0..59 } ?: return null
    if (min > (Long.MAX_VALUE - sec * 1000) / 60000) return null
    return min * 60000 + sec * 1000
}

internal fun recordArgs(
    record: PomodoroRecord?, duration: Long?, taskId: Long?, reward: Boolean, end: Long,
): Arguments? {
    if (duration == null || duration <= 30_000 || taskId != null && taskId <= 0) return null
    if (record == null) {
        if (end <= duration) return null
    } else {
        val start = record.startTime ?: return null
        val stop = record.endTime ?: return null
        if ((record.id ?: 0) <= 0 || start <= 0 || stop <= start || duration > stop - start) return null
        // Android marks edited records abandoned when receiveReward is false, even if previously paid.
        if (record.reward > 0 && !reward) return null
    }
    return buildList {
        if (record == null) {
            add("start_time" to (end - duration).toString())
            add("end_time" to end.toString())
        } else add("edit_item_id" to record.id.toString())
        add("duration" to duration.toString())
        add("reward_tomatoes" to reward.toString())
        add("ui" to "false")
        taskId?.let { add("task_id" to it.toString()) }
    }
}

internal data class RecordPage(
    val records: List<PomodoroRecord> = emptyList(),
    val offset: Int = 0,
    val more: Boolean = false,
) {
    fun append(next: List<PomodoroRecord>, pageSize: Int): RecordPage {
        val seen = records.mapNotNullTo(hashSetOf()) { it.id }
        val fresh = next.filter { row -> row.id?.let(seen::add) ?: true }
        return RecordPage(records + fresh, offset + next.size, fresh.isNotEmpty() && next.size >= pageSize)
    }
}

internal data class TomatoBalance(val available: Int, val total: Int) {
    fun allows(action: String, amount: Int): Boolean {
        val delta = when (action) {
            "increase" -> amount.toLong()
            "decrease" -> -amount.toLong()
            "set" -> amount.toLong() - available
            else -> return false
        }
        return amount >= 0 && delta != 0L && available + delta in 0L..Int.MAX_VALUE.toLong() &&
            total.toLong() + maxOf(0L, delta) <= Int.MAX_VALUE
    }
}
