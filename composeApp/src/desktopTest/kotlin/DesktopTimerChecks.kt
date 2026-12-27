package net.lifeupapp.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.lifeupapp.app.ui.page.pomodoro.*

internal fun desktopTimerChecks() {
    val t = 1_760_000_000_000L
    val idle = DesktopTimer(label = " Read ", taskId = 7, taskName = "Book")
    check(idle.start(t, 0) == idle)
    val down = idle.start(t, 60_000)
    check(down.active && down.running)
    check(down.select(TimerMode.UP) == down)
    check(down.start(t + 1) == down)
    check(down.autoFinish(t + 59_999) == null)
    check(down.autoFinish(t + 60_000)?.second == LocalFocusRecord(t, t + 60_000, 60_000, 7, "Read", "Book"))
    val paused = down.pause(t + 12_000)
    check(paused.active && !paused.running)
    check(paused.elapsed(t + 900_000) == 12_000L)
    check(paused.autoFinish(t + 900_000) == null)
    check(paused.select(TimerMode.UP) == paused)
    check(paused.finish(t + 40_000)?.second?.duration == 12_000L)
    val reopened = Json.decodeFromString<DesktopTimer>(Json.encodeToString(paused))
    val resumed = reopened.resume(t + 100_000)
    check(resumed.resume(t + 101_000) == resumed)
    val afterSleep = Json.decodeFromString<DesktopTimer>(Json.encodeToString(resumed))
    val (next, record) = checkNotNull(afterSleep.autoFinish(t + 600_000))
    check(record == LocalFocusRecord(t, t + 148_000, 60_000, 7, "Read", "Book"))
    check(afterSleep.finish(t + 700_000)?.second == record)
    check(!next.active && next.workMillis == 60_000L)
    check(next.autoFinish(t + 700_000) == null && next.finish(t + 700_000) == null)
    check(down.abandon().autoFinish(t + 100_000) == null)
    for (stage in listOf(Stage.SHORT, Stage.LONG)) {
        val rest = idle.select(TimerMode.DOWN, stage).start(t, 5_000)
        check(rest.isBreak && rest.workMillis == idle.workMillis)
        check(rest.finish(t + 1000)?.second == null)
        val (ready, noRecord) = checkNotNull(rest.autoFinish(t + 5000))
        check(ready.stage == Stage.WORK && !ready.active && noRecord == null)
    }
    val up = idle.copy(label = "").select(TimerMode.UP).start(t)
    check(up.select(TimerMode.DOWN) == up)
    check(up.autoFinish(t + 86_400_000) == null)
    val count = up.pause(t + 5_000).resume(t + 15_000).pause(t + 20_000).resume(t + 60_000)
    check(count.elapsed(t + 61_000) == 11_000L)
    check(count.finish(t + 61_000)?.second == LocalFocusRecord(t, t + 61_000, 11_000, 7, "Book", "Book"))
    check(up.finish(t) == null)
    check(up.elapsed(t - 1) == 0L)
    check(DesktopTimer().start(t, 1000).autoFinish(t + 2000)?.second == LocalFocusRecord(t, t + 1000, 1000))
}
