package net.lifeupapp.app

import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonPrimitive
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
        cycleStoreChecks(scope, FocusFile(dir.resolve("cycle.json")))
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
        // Two windows wake at slightly different times, but both observed the same running set.
        val shared = dir.resolve("shared-cycle.json")
        val work = DesktopTimer().start(record.startTime)
        FocusFile(shared).write(FocusJournal(work))
        val windows = listOf(FocusFile(shared), FocusFile(shared))
        val snapshots = windows.map { it.load() }
        windows.forEachIndexed { index, window ->
            val initial = snapshots[index].timer
            val due = record.startTime + initial.workMillis
            val rest = initial.autoFinish(due + index)!!.first
            val next = rest.autoFinish(due + rest.shortMillis + 2 + index)!!.first
            val (after, completed) = next.autoFinish(due + rest.shortMillis + initial.workMillis + 5)!!
            val entry = FocusEntry(checkNotNull(completed), id = "timer-${completed.startTime}")
            window.write(FocusJournal(after, listOf(entry)))
        }
        val combined = FocusFile(shared).load().entries
        check(combined.size == 1) { "Duplicate round: ${combined.map { it.id }}" }
        val legacy = dir.resolve("legacy.json")
        Files.writeString(legacy, """{"entries":[{"id":"old","record":{"startTime":1,"endTime":50001,"duration":50000},"synced":true}]}""")
        check(FocusFile(legacy).load().entries.single().let { it.synced && !it.taskUnverified })
        Files.writeString(legacy, """{"entries":[{"id":"old","record":{"startTime":1800000000000,"endTime":1800000080000,"duration":60000}}]}""")
        val upgraded = DesktopFocusStore(scope, { host }, FocusFile(legacy), FocusSync(
            read = { phone }, add = { error("Stored legacy session was sent twice") },
            keyedAdd = { error("Legacy retry was assigned a new client id") },
        ), capabilities = { setOf(RECORD_KEY) })
        until { upgraded.journal != null }
        upgraded.send("old")
        until { upgraded.sending.isEmpty() }
        check(upgraded.journal!!.entries.single().synced && upgraded.flush())
        linkedRetryChecks(scope, dir, linked)
        val pages = FocusSync({ path ->
            if ("offset=0" in path) (1L..100L).map { PomodoroRecord(it, 1L, 2L, 1L, 0.0) }
            else phone.toList()
        }, { error("Page two already contains this record") })
        var existing = false
        check(pages.sync(record, onExisting = { existing = true }) { true } && existing)
        val fresh = FocusSync({ emptyList() }, { check(it.toMap()["task_id"] == "14") })
        check(fresh.sync(linked, onExisting = { error("New link was acknowledged") }) { true })
        manualRetryChecks()
        keyedFocusChecks(record)
    } finally {
        scope.cancel()
        dir.toFile().deleteRecursively()
    }
}

private suspend fun cycleStoreChecks(scope: CoroutineScope, file: FocusFile) {
    suspend fun until(done: () -> Boolean) = withTimeout(6000L) { while (!done()) delay(10) }
    val idle = DesktopTimer(workMillis = 1000, shortMillis = 1000, longMillis = 1000, longBreakEvery = 2)
    val start = System.currentTimeMillis() - 3000
    val overdue = idle.start(start).autoFinish(start + 1000)!!.first
    file.write(FocusJournal(overdue))
    val store = DesktopFocusStore(scope, { null }, file)
    until { store.journal?.timer == idle }
    check(store.journal!!.entries.isEmpty())
    val first = idle.start(System.currentTimeMillis())
    store.change(idle, first)
    until { store.journal!!.timer.stage == Stage.SHORT }
    val stale = first.autoFinish(first.startedAt!! + first.workMillis)!!
    store.finish(first, stale.first, stale.second)
    check(store.journal!!.entries.size == 1)
    until { !store.journal!!.timer.active }
    check(store.flush())
    val saved = file.load()
    check(saved.timer == idle && saved.entries.size == 2)
    check(saved.entries.all { it.record.duration == idle.workMillis })
    check(saved.entries.first().record.startTime == saved.entries.last().record.endTime + idle.shortMillis)

    val linked = DesktopFocusStore(scope, { "phone" }, file)
    until { linked.journal != null }
    val short = idle.copy(stage = Stage.SHORT, round = 1).start(System.currentTimeMillis())
    linked.change(idle, short)
    linked.observePhone(true)
    until { linked.journal!!.timer != short }
    check(linked.journal!!.timer == idle && linked.flush())
    check(file.load().entries == saved.entries)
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

private suspend fun keyedFocusChecks(record: LocalFocusRecord) {
    val receipt = mapOf(
        "task_id" to JsonPrimitive(14), "record_id" to JsonPrimitive(99), "duplicate" to JsonPrimitive(true),
    )
    val keys = mutableListOf<String>()
    val sync = FocusSync(read = { error("A keyed add must not match records by time") }, keyedAdd = {
        keys += it.toMap().getValue("client_record_id")
        receipt
    })
    check(sync.sync(record, clientId = "first") { true })
    check(sync.sync(record, clientId = "second") { true })
    check(!sync.sync(record.copy(taskId = 22), clientId = "third") { true })
    check(keys == listOf("first", "second", "third"))

    val args = record.syncArgs()!!
    val manual = ManualAdds(sync)
    var lost: String? = null
    try {
        manual.submitKeyed(args) {
            lost = it.toMap()["client_record_id"]
            throw IOException("Interrupted")
        }
        error("Missing failure")
    } catch (_: IOException) {
        check(manual.keyedPending(args))
        check(!manual.keyedPending(args + ("task_id" to "4444")))
        check(!manual.keyedPending(args + ("reward_tomatoes" to "true")))
    }
    manual.submitKeyed(args) {
        check(lost != null && it.toMap()["client_record_id"] == lost)
        receipt
    }
    check(!manual.keyedPending(args))
    check(linkArgs(99, null)!!.toMap() == mapOf(
        "edit_item_id" to "99", "link_only" to "true", "clear_task" to "true",
    ))
    val timer = PhoneTimer(RunState.STOPPED, RunState.RUNNING, Stage.WORK, null, null, 100L, null, true,
        countUpSessionId = "up-1")
    check(timer.session(TimerMode.UP) == "up-1" && timer.session(TimerMode.DOWN) == null)
    val capabilities = setOf("pomodoro.expected_session_id")
    val start = timerArgs("start", TimerMode.DOWN)
    val idle = timer.copy(up = RunState.STOPPED)
    check(idle.guard(start, TimerMode.DOWN, capabilities)!!.toMap()["expected_session_id"] == "idle")
    check(idle.copy(down = RunState.PAUSED).guard(start, TimerMode.DOWN, capabilities) == null)
    check(idle.guard(start, TimerMode.DOWN, emptySet()) == start)
    val pause = timerArgs("pause", TimerMode.UP)
    check(timer.guard(pause, TimerMode.UP, emptySet()) == pause)
    check(timer.guard(pause, TimerMode.UP, setOf("pomodoro.expected_session_id"))!!
        .toMap()["expected_session_id"] == "up-1")
    check(!timer.copy(countUpSessionId = "up-2").allowsCommand(timer, TimerMode.UP, TimerMode.UP, "pause"))
}

private suspend fun linkedRetryChecks(scope: CoroutineScope, dir: java.nio.file.Path, linked: LocalFocusRecord) {
    val sent = mutableListOf<Arguments>()
    val sync = FocusSync(read = { error("Never convert to a time-based lookup") }, keyedAdd = { args ->
        sent += args
        if (sent.size == 1) throw IOException("Saved but reply lost")
        mapOf("task_id" to JsonPrimitive(14), "record_id" to JsonPrimitive(101), "duplicate" to JsonPrimitive(true))
    })
    fun open(present: Boolean) = DesktopFocusStore(
        scope, { "phone" }, FocusFile(dir.resolve("linked.json")), sync, { setOf(RECORD_KEY) },
        taskMatches = { check(present) { "Prior task need not remain active" }; true },
    )
    suspend fun until(done: () -> Boolean) = withTimeout(6000L) { while (!done()) delay(10) }
    val initial = open(true)
    until { initial.journal != null }
    initial.add(linked)
    check(initial.flush())
    val id = initial.journal!!.entries.single().id
    initial.send(id, withTask = true)
    until { initial.sending.isEmpty() }
    check(id in initial.failed && sent.single().toMap()["task_id"] == "14")
    val reopened = open(false)
    until { reopened.journal != null }
    check(reopened.journal!!.entries.single().retryWithTask == true)
    reopened.send(id, withTask = false)
    check(reopened.sending.isEmpty() && sent.size == 1)
    reopened.send(id, withTask = true)
    until { reopened.sending.isEmpty() }
    check(reopened.journal!!.entries.single().synced && sent.size == 2 && sent[0] == sent[1])
    check(reopened.flush())
}
