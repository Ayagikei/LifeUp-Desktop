package net.lifeupapp.app.ui.page.pomodoro

import kotlinx.serialization.Serializable

@Serializable
internal data class LocalFocusRecord(
    val startTime: Long,
    val endTime: Long,
    val duration: Long,
    val taskId: Long? = null,
    val label: String = "",
    val taskName: String = "",
    val source: String? = null,
)

// Only transitions are stored. Reconstruct the running segment from its start across sleep/relaunch.
@Serializable
internal data class DesktopTimer(
    val mode: TimerMode = TimerMode.DOWN,
    val stage: Stage = Stage.WORK,
    val workMillis: Long = 25 * 60_000L,
    val shortMillis: Long = 5 * 60_000L,
    val longMillis: Long = 15 * 60_000L,
    val label: String = "",
    val taskId: Long? = null,
    val taskName: String = "",
    val taskSource: String? = null,
    val startedAt: Long? = null,
    val runningSince: Long? = null,
    val accumulated: Long = 0,
) {
    val active get() = startedAt != null
    val running get() = runningSince != null
    val isBreak get() = mode == TimerMode.DOWN && stage != Stage.WORK
    val target get() = when (stage) {
        Stage.WORK -> workMillis
        Stage.SHORT -> shortMillis
        Stage.LONG -> longMillis
    }

    fun select(next: TimerMode, phase: Stage = Stage.WORK): DesktopTimer =
        if (active) this else copy(mode = next, stage = if (next == TimerMode.UP) Stage.WORK else phase)

    fun start(now: Long, duration: Long = target): DesktopTimer {
        if (active || (mode == TimerMode.DOWN && duration <= 0)) return this
        val configured = if (mode == TimerMode.UP) this else when (stage) {
            Stage.WORK -> copy(workMillis = duration)
            Stage.SHORT -> copy(shortMillis = duration)
            Stage.LONG -> copy(longMillis = duration)
        }
        return configured.copy(startedAt = now, runningSince = now, accumulated = 0)
    }

    fun elapsed(now: Long): Long {
        val segment = runningSince ?: return accumulated
        val delta = (now - segment).coerceAtLeast(0)
        return accumulated + delta.coerceAtMost(Long.MAX_VALUE - accumulated)
    }

    fun pause(now: Long): DesktopTimer =
        if (!running || autoFinish(now) != null) this else copy(accumulated = elapsed(now), runningSince = null)

    fun resume(now: Long): DesktopTimer =
        if (!active || running) this else copy(runningSince = now)

    fun abandon(): DesktopTimer = copy(startedAt = null, runningSince = null, accumulated = 0)

    fun finish(now: Long): Pair<DesktopTimer, LocalFocusRecord?>? {
        val start = startedAt ?: return null
        val elapsed = elapsed(now)
        val expired = mode == TimerMode.DOWN && elapsed >= target
        // Do not count the time spent asleep after the actual deadline.
        val end = if (expired && runningSince != null) runningSince + (target - accumulated) else now
        val duration = if (expired) target else elapsed
        val next = abandon()
        if (isBreak) return next.copy(stage = Stage.WORK) to null
        if (duration <= 0 || end - start < duration) return null
        return next to LocalFocusRecord(start, end, duration, taskId, label.trim().ifEmpty { taskName }, taskName, taskSource)
    }
}

internal fun DesktopTimer.autoFinish(now: Long): Pair<DesktopTimer, LocalFocusRecord?>? =
    if (running && mode == TimerMode.DOWN && elapsed(now) >= target) finish(now) else null
