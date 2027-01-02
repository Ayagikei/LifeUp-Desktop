package net.lifeupapp.app

import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.data.PomodoroRecord
import net.lifeupapp.app.ui.page.pomodoro.*
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException
import java.time.ZoneOffset

fun timerChecks() {
    val reply = buildJsonObject {
        put("countdown_state", "stopped")
        put("countdown_stage", "work")
        put("count_up_state", "paused")
        put("count_up_elapsed_millis", "65000")
        put("selected_task_id", 0)
        put("can_start_in_background", false)
    }
    val status = checkNotNull(PhoneTimer.parse(reply))
    for (id in listOf(JsonNull, JsonPrimitive("null"))) {
        val stopped = checkNotNull(PhoneTimer.parse(reply + ("countdown_session_id" to id)))
        check(stopped == status)
        val start = timerArgs("start", TimerMode.DOWN)
        check(stopped.guard(start, TimerMode.DOWN, setOf("pomodoro.expected_session_id"))!!
            .toMap()["expected_session_id"] == "idle")
    }
    check(!status.taskLocked && status.taskId == null && status.background == false)
    check(status.up == RunState.PAUSED && durationText(status.elapsed) == "1:05")
    check(status.copy(down = RunState.RUNNING).taskLocked)
    check(!status.copy(down = RunState.RUNNING, stage = Stage.SHORT).taskLocked)
    check(PhoneTimer.parse(emptyMap()) == null)
    timerModeChecks(status)
    timerPollingChecks()
    val desktop = DesktopTimer()
    val active = desktop.start(1000)
    val paused = active.pause(61000)
    check(!desktop.canToggleTimer(true) && !paused.canToggleTimer(true))
    check(active.canToggleTimer(true) && desktop.canToggleTimer(false) && paused.canToggleTimer(false))
    check(paused.finish(62000)?.second?.duration == 60000L && !paused.abandon().active)
    check(selectionArgs(null).toMap() == mapOf("action" to "select_task", "clear_task" to "true"))
    check(selectionArgs(52).toMap()["task_id"] == "52")
    for (stage in Stage.entries) {
        val args = timerArgs("start", TimerMode.DOWN, stage).toMap()
        check(args["stage"] == stage.token && args["mode"] == "countdown" && "duration" !in args)
    }
    check("stage" !in timerArgs("start", TimerMode.UP).toMap())
    check(timerArgs("complete", TimerMode.UP, reward = false).toMap()["receive_reward"] == "false")
    check(timerArgs("complete", TimerMode.UP, reward = true).toMap()["receive_reward"] == "true")
    check(runCatching { timerArgs("complete", TimerMode.UP) }.isFailure)
    check(runCatching { timerArgs("start", TimerMode.UP, Stage.WORK) }.isFailure)
    check(durationMillis("1", "60") == null && durationMillis(Long.MAX_VALUE.toString(), "0") == null)
    check(parseEnd("2026-02-29 01:02:03", ZoneOffset.UTC) == null)
    check(parseEnd("1970-01-01 00:01:00", ZoneOffset.UTC) == 60000L)
    val record = PomodoroRecord(123, 1000, 61000, 60000, 0.0)
    check(recordArgs(record, 30000, null, false, 0) == null)
    check(recordArgs(record, 60001, null, false, 0) == null)
    check(recordArgs(record, 60000, null, true, 0)?.toMap()?.get("edit_item_id") == "123")
    check(recordArgs(record.copy(reward = 1.0), 60000, null, false, 0) == null)
    val end = manualEndMinute(3_659_999L)
    check(end == 3_600_000L && recordArgs(null, 60_000, null, false, end) ==
        recordArgs(null, 60_000, null, false, checkNotNull(parseEnd("1970-01-01 01:00:00", ZoneOffset.UTC))))
    val args = checkNotNull(recordArgs(null, 30001, 2, false, 90000)).toMap()
    check(args["start_time"] == "59999" && args["task_id"] == "2" && args["reward_tomatoes"] == "false")
    check(recordArgs(null, Long.MAX_VALUE, null, false, 90000) == null)
    val page = RecordPage().append(listOf(record, record.copy(id = 124)), 2)
    check(page.more && page.offset == 2)
    val next = page.append(listOf(record.copy(id = 124), record.copy(id = 125)), 2)
    check(next.records.size == 3 && next.offset == 4 && next.more)
    check(!next.append(page.records, 2).more)
    val balance = TomatoBalance(2, 4)
    check(balance.allows("set", 0) && !balance.allows("set", 2))
    check(balance.allows("decrease", 2) && !balance.allows("decrease", 3))
    check(!balance.allows("increase", Int.MAX_VALUE))
}

private fun timerModeChecks(paused: PhoneTimer) {
    val up = TimerMode.UP
    val down = TimerMode.DOWN
    val idle = paused.copy(up = RunState.STOPPED)
    val counting = idle.copy(up = RunState.RUNNING)
    val focusing = idle.copy(down = RunState.RUNNING, sessionId = "A")
    check(idle.displayMode(null, null) == down)
    check(idle.copy(phoneMode = up).displayMode(null, null) == up)
    check(paused.displayMode(null, null) == up)
    check(counting.displayMode(idle, down) == up)
    check(focusing.displayMode(counting, up) == down)
    check(counting.displayMode(counting, down) == down)
    check(paused.displayMode(counting, up) == up)
    check(idle.displayMode(paused, up) == up)
    check(idle.allowsCommand(idle, up, up, "start"))
    check(idle.allowsCommand(idle, down, down, "start"))
    check(!idle.allowsCommand(idle, down, up, "start"))
    check(!counting.allowsCommand(idle, up, up, "start"))
    check(!counting.allowsCommand(idle, down, down, "start"))
    check(!focusing.allowsCommand(idle, up, up, "start"))
    check(!counting.allowsCommand(counting, down, down, "skip"))
    check(!focusing.allowsCommand(focusing, down, down, "select_task"))
    check(focusing.copy(remaining = 9000).allowsCommand(focusing, down, down, "pause"))
    check(!focusing.copy(sessionId = "B").allowsCommand(focusing, down, down, "abandon"))
    check(!idle.copy(taskId = 7).allowsCommand(idle, up, up, "start"))
    check(!idle.copy(stage = Stage.LONG).allowsCommand(idle, down, down, "skip"))
    check(!idle.allowsCommand(paused, up, up, "complete"))
    check(paused.allowsCommand(paused, up, up, "complete"))
    check(paused.allowsCommand(paused, up, up, "start"))
    check(paused.allowsCommand(paused, down, down, "start"))
    check(paused.copy(down = RunState.RUNNING).displayMode(paused, up) == down)
}

private fun timerPollingChecks() {
    for (running in listOf(false, true)) {
        for (failures in listOf(0, 1, 6)) {
            check(timerPollDelay(remote = false, running, failures, authFailed = false) == null)
            check(timerPollDelay(remote = true, running, failures, authFailed = true) == null)
        }
    }
    check(timerPollDelay(true, true, 0, false) == 2_000L)
    check(timerPollDelay(true, false, 0, false) == 15_000L)
    check((1..7).map { timerPollDelay(true, false, it, false) } ==
        listOf(4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L))
    check(timerPollDelay(true, false, Int.MAX_VALUE, false) == 60_000L)
    check(HttpException(ApiError.AuthenticationError).isTimerAuthFailure())
    check(HttpException(ApiError.UnknownError(403)).isTimerAuthFailure())
    check(!HttpException(ApiError.NetworkError).isTimerAuthFailure())
    check(!HttpException(ApiError.UnknownError(500)).isTimerAuthFailure())
}
