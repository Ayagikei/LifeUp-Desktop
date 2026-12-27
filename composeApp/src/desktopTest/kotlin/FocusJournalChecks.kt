package net.lifeupapp.app

import kotlinx.coroutines.*
import net.lifeupapp.app.datasource.data.PomodoroRecord
import net.lifeupapp.app.ui.page.pomodoro.*
import java.io.IOException
import java.nio.file.Files

internal suspend fun focusJournalChecks() = withContext(Dispatchers.Main) {
    val dir = Files.createTempDirectory("focus-history")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
        val file = FocusFile(dir.resolve("focus.json"))
        val record = LocalFocusRecord(1_800_000_000_000, 1_800_000_080_000, 60_000, 14, "Book")
        val args = record.syncArgs()!!.toMap()
        check(args["start_time"] == record.startTime.toString() && args["duration"] == "60000")
        check(args["task_id"] == "14" && args["reward_tomatoes"] == "false" && "label" !in args)
        check(record.copy(duration = 30_000).syncArgs() == null)
        var writes = 0
        val phone = mutableListOf<PomodoroRecord>()
        val sync = FocusSync({ phone.toList() }, {
            writes++
            val fields = it.toMap()
            phone.add(PomodoroRecord(18L, fields.getValue("start_time").toLong(),
                fields.getValue("end_time").toLong(), fields.getValue("duration").toLong(), 0.0))
            throw IOException("Lost response after insertion")
        })
        val timer = DesktopTimer().select(TimerMode.UP).start(record.startTime).pause(record.startTime + 60_000)
        file.write(FocusJournal(timer))
        var host: String? = null
        val store = DesktopFocusStore(scope, { host }, file, sync)
        suspend fun until(done: () -> Boolean) = withTimeout(6000L) { while (!done()) delay(10) }
        until { store.journal != null }
        check(store.journal?.timer == timer)
        repeat(2) { store.finish(timer, timer.abandon(), record) }
        val id = store.journal!!.entries.single().id
        store.send(id)
        check(writes == 0 && store.flush())
        host = "phone"
        repeat(2) { store.send(id) }
        until { store.sending.isEmpty() }
        check(writes == 1 && id in store.failed && !store.journal!!.entries.single().synced)
        val reopened = DesktopFocusStore(scope, { host }, file, sync)
        until { reopened.journal != null }
        reopened.send(id)
        until { reopened.sending.isEmpty() }
        check(writes == 1 && reopened.flush() && file.load().entries.single().synced)
        reopened.remove(id)
        check(reopened.flush() && file.load().entries.isEmpty() && phone.size == 1)
        val old = DesktopTimer().start(System.currentTimeMillis() - 150_000, 60_000)
        file.write(FocusJournal(old))
        val resumed = DesktopFocusStore(scope, { null }, file)
        until { resumed.journal?.entries?.size == 1 }
        check(resumed.flush() && file.load().entries.single().record.duration == 60_000L)
        check(!resumed.journal!!.timer.active)
        val other = FocusSync({ host = "other"; emptyList() }, { error("Changed endpoint") })
        check(!other.sync(record) { host == "phone" })
        val linked = record.copy(taskName = "Book", source = "phone")
        val tasks = listOf(net.lifeupapp.app.ui.component.PickerOption(14, "Book"))
        check(!store.canLink(linked, tasks))
        host = "phone"
        check(store.canLink(linked, tasks) && !store.canLink(linked.copy(taskName = "Wrong"), tasks))
        val unavailable = DesktopFocusStore(scope, { null }, FocusFile(dir.resolve("missing/data.json")))
        until { unavailable.journal != null }
        Files.writeString(dir.resolve("missing"), "not a directory")
        unavailable.add(record)
        check(!unavailable.flush() && unavailable.writeFailed && unavailable.journal!!.entries.isNotEmpty())
        val windowA = FocusFile(dir.resolve("shared.json"))
        val windowB = FocusFile(dir.resolve("shared.json"))
        val a = windowA.load()
        val b = windowB.load()
        val first = FocusEntry(record)
        val second = FocusEntry(record.copy(label = "Another"))
        windowA.write(a.copy(entries = listOf(first)))
        windowB.write(b.copy(entries = listOf(second)))
        val matched = first.copy(synced = true, taskUnverified = true)
        windowA.write(a.copy(entries = listOf(matched)))
        check(windowB.load().entries.toSet() == setOf(matched, second))
        val legacy = dir.resolve("legacy.json")
        Files.writeString(legacy, """{"entries":[{"id":"old","record":{"startTime":1,"endTime":50001,"duration":50000},"synced":true}]}""")
        check(FocusFile(legacy).load().entries.single().let { it.synced && !it.taskUnverified })
        val pages = FocusSync({ path ->
            if ("offset=0" in path) (1L..100L).map { PomodoroRecord(it, 1L, 2L, 1L, 0.0) }
            else phone.toList()
        }, { error("Page two already contains this record") })
        var existing = false
        check(pages.sync(record, onExisting = { existing = true }) { true } && existing)
        val fresh = FocusSync({ emptyList() }, { check(it.toMap()["task_id"] == "14") })
        check(fresh.sync(linked, onExisting = { error("New link was acknowledged") }) { true })
        manualRetryChecks()
    } finally {
        scope.cancel()
        dir.toFile().deleteRecursively()
    }
}

private suspend fun manualRetryChecks() {
    val args = checkNotNull(recordArgs(null, 60000, 14, true, 90000))
    val retry = checkNotNull(recordArgs(null, 60000, null, false, 90000))
    val other = checkNotNull(recordArgs(null, 60000, 14, true, 90001))
    var reads = 0
    var saved = true
    val phones = ManualAddsByPhone(FocusSync(read = { path ->
        reads++
        if ("offset=0" in path) (1L..100L).map { PomodoroRecord(it, 30000, 90000, 59000, 0.0) }
        else if (saved) listOf(PomodoroRecord(101, 30000, 90000, 60000, 1.0)) else emptyList()
    }))
    val firstPage = phones.forPhone("mobile", "123")
    check(runCatching { firstPage.submit(args, { true }) { throw IOException("Lost response") } }.exceptionOrNull() is IOException)
    check(phones.forPhone("other", "123").status(retry) == null)
    check(phones.forPhone("mobile", "124").status(retry) == null)
    val manual = phones.forPhone("mobile", "123")
    check(manual.status(retry) == FocusSync.Lookup.INCOMPLETE && reads == 0)
    check(manual.submit(other, { true }) { emptyMap() } != null && reads == 0)
    check(manual.submit(retry, { true }) { error("Duplicate submission") } == null)
    check(manual.status(args) == FocusSync.Lookup.FOUND && reads == 2)
    saved = false
    check(manual.submit(args, { false }) { error("Disconnected") } == null)
    check(manual.submit(args, { true }) { emptyMap() } != null && reads == 4)
    check(manual.status(args) == null)
}
