package net.lifeupapp.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.lifeupapp.app.ui.page.pomodoro.*

internal fun desktopTimerChecks() {
    val t = 1_760_000_000_000L
    cycleChecks(t)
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

private fun cycleChecks(start: Long) {
    check(cycleDuration("25") == 1_500_000L && cycleDuration(" 0：07 ") == 7_000L)
    check(cycleDuration("0") == null && cycleDuration("1:60") == null && cycleDuration("1:2:3") == null)
    val defaults = DesktopTimer()
    check(defaults.workMillis == 1_500_000L && defaults.shortMillis == 300_000L)
    check(defaults.longMillis == 900_000L && defaults.longBreakEvery == 4)
    var timer = defaults.start(start)
    var time = start
    for (round in 1..4) {
        check(timer.running && timer.stage == Stage.WORK && timer.round == round)
        time += timer.workMillis
        val (rest, record) = checkNotNull(timer.autoFinish(time))
        check(record == LocalFocusRecord(time - timer.workMillis, time, timer.workMillis))
        check(rest.running && rest.round == round && rest.stage == if (round < 4) Stage.SHORT else Stage.LONG)
        time += rest.target
        val (next, noRecord) = checkNotNull(rest.autoFinish(time))
        check(noRecord == null)
        timer = next
    }
    check(timer == defaults)
    val custom = defaults.copy(longBreakEvery = 2, workMillis = 5000, shortMillis = 3000, longMillis = 4000,
        taskId = 7, taskName = "Book", taskSource = "phone")
    val first = custom.start(start)
    check(first.autoFinish(start + 7500)?.first?.running == true)
    check(first.autoFinish(start + 8000)?.first == custom)
    check(first.autoFinish(start + 5000, restoring = true)?.first == custom)
    val rest = checkNotNull(first.autoFinish(start + 5000)).first
    check(rest.skipBreak(start + 6000, phoneRunning = true) == rest)
    check(rest.autoFinish(start + 8000, phoneRunning = true) == custom to null)
    check(first.autoFinish(start + 5000, phoneRunning = true)?.second?.duration == 5000L)
    check(rest.copy(workMillis = 1000).autoFinish(start + 9000)?.first?.active == false)
    val paused = rest.pause(start + 6000)
    check(paused.autoFinish(start + 30000) == null && paused.elapsed(start + 30000) == 1000L)
    val reopened = Json.decodeFromString<DesktopTimer>(Json.encodeToString(paused))
    val resumed = reopened.resume(start + 30000)
    check(resumed.autoFinish(start + 31999) == null)
    val skipped = resumed.skipBreak(start + 31000)
    check(skipped.round == 2 && skipped.running && skipped.stage == Stage.WORK)
    val (long, record) = checkNotNull(skipped.autoFinish(start + 36000))
    check(long.running && long.stage == Stage.LONG && long.target == 4000L)
    check(record == LocalFocusRecord(start + 31000, start + 36000, 5000, 7, "Book", "Book", "phone"))
    check(long.skipBreak(start + 37000) == custom)
    check(skipped.abandon() == custom && resumed.abandon() == custom)
    check(skipped.skipBreak(start + 31500) == skipped)
    val (stopped, partial) = checkNotNull(skipped.finish(start + 32000))
    check(stopped == custom && partial?.duration == 1000L)
    check(resumed.autoFinish(start + 600000) == custom to null)
    val legacy = Json.decodeFromString<DesktopTimer>("""{"workMillis":60000,"label":"Read","taskId":7}""")
    check(legacy == defaults.copy(workMillis = 60000, label = "Read", taskId = 7))
}
