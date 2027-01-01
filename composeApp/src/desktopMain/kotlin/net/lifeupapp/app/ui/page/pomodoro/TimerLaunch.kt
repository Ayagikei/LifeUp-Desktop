package net.lifeupapp.app.ui.page.pomodoro

import kotlinx.coroutines.delay
import net.lifeupapp.app.datasource.ApiServiceImpl

internal enum class StartNotice { OBSERVED, UNCONFIRMED }
internal data class TimerStart(val reply: Reply, val notice: StartNotice? = null)

internal suspend fun timerStatus(generation: Long): Reply =
    checkNotNull(ApiServiceImpl.timerRequest(listOf("action" to "status"), generation)).rawData

private fun PhoneTimer.hasLaunchIdentity(): Boolean {
    if (!launchFieldsPresent || phoneMode == null || countUpSessionId.isNullOrBlank() ||
        countUpSessionId == "null" || (countUpSessionId == "idle") != (up == RunState.STOPPED)) return false
    if (sessionId != null && (sessionId.isBlank() || sessionId == "idle")) return false
    // A completed/cancelled countdown can be stopped and still have its own session.
    return when (down) {
        RunState.STOPPED -> phase == null || if (sessionId == null) phase == "idle" else phase in setOf("completed", "cancelled")
        else -> sessionId != null && (phase == null || phase == down.token)
    }
}

private fun PhoneTimer.observedStart(shown: PhoneTimer, mode: TimerMode, stageRequested: Stage): Boolean {
    if (!hasLaunchIdentity() || phoneMode != mode || state(mode) != RunState.RUNNING ||
        taskId != shown.taskId || stage != stageRequested) return false
    val other = if (mode == TimerMode.DOWN) TimerMode.UP else TimerMode.DOWN
    if (state(other) != shown.state(other) || session(other) != shown.session(other)) return false
    return if (shown.state(mode) == RunState.PAUSED) session(mode) == shown.session(mode)
    else session(mode) != shown.session(mode)
}

internal suspend fun startPhoneTimer(
    shown: PhoneTimer, mode: TimerMode, args: Arguments, capabilities: Set<String>, generation: Long,
): TimerStart {
    val stage = args.toMap()["stage"]?.let { token -> Stage.entries.single { it.token == token } }
    require(args == timerArgs("start", mode, stage) && shown.running == null)
    require(stage == null || shown.down == RunState.STOPPED)
    val guarded = requireNotNull(shown.guard(args, mode, capabilities))
    val receipt = ApiServiceImpl.timerRequest(guarded, generation) {
        if (!shown.hasLaunchIdentity()) return@timerRequest false
        val fresh = PhoneTimer.parse(timerStatus(generation)) ?: return@timerRequest false
        fresh.hasLaunchIdentity() && fresh.allowsCommand(shown, mode, mode, "start")
    }
    if (receipt != null) return TimerStart(receipt.rawData)

    // The Activity may still be waiting for RESUMED. Read once, then leave updates to normal polling.
    delay(750)
    val reply = timerStatus(generation)
    val observed = PhoneTimer.parse(reply)?.observedStart(shown, mode, stage ?: shown.stage) == true
    return TimerStart(reply, if (observed) StartNotice.OBSERVED else StartNotice.UNCONFIRMED)
}
