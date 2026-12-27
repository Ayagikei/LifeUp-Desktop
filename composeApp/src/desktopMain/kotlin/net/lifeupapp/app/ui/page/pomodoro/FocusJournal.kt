package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.PomodoroRecord
import net.lifeupapp.app.ui.page.status.request
import java.io.IOException
import java.nio.file.*
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.util.UUID

@Serializable
internal data class FocusEntry(
    val record: LocalFocusRecord,
    val id: String = UUID.randomUUID().toString(),
    val synced: Boolean = false,
    val taskUnverified: Boolean = false,
)

@Serializable
internal data class FocusJournal(
    val timer: DesktopTimer = DesktopTimer(),
    val entries: List<FocusEntry> = emptyList(),
)

internal class FocusFile(
    private val file: Path = Paths.get(System.getProperty("user.home"), ".lifeup-desktop", "focus.json")
) {
    private var previous = FocusJournal()

    private fun read(): FocusJournal = try {
        json.decodeFromString<FocusJournal>(Files.readString(file))
    } catch (_: NoSuchFileException) {
        FocusJournal()
    }

    suspend fun load(): FocusJournal = withContext(Dispatchers.IO) {
        read().also { previous = it }
    }

    // Another app window may have added or synced sessions since this one opened.
    private fun merge(disk: FocusJournal, next: FocusJournal): FocusJournal {
        if (disk == previous) return next
        val oldIds = previous.entries.mapTo(hashSetOf()) { it.id }
        val local = next.entries.associateBy { it.id }
        val saved = disk.entries.associateBy { it.id }
        val added = next.entries.filter { it.id !in oldIds && it.id !in saved }
        val existing = disk.entries.filter { it.id !in oldIds || it.id in local }.map {
            val updated = local[it.id]
            if (!it.synced && updated?.synced == true) updated else it
        }
        return FocusJournal(if (next.timer != previous.timer) next.timer else disk.timer, added + existing)
    }

    suspend fun write(value: FocusJournal) = withContext(Dispatchers.IO) {
        Files.createDirectories(file.parent)
        val lockPath = file.resolveSibling(file.fileName.toString() + ".lock")
        try {
            FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
                channel.lock().use {
                    replace(merge(read(), value))
                    previous = value
                }
            }
        } catch (e: OverlappingFileLockException) {
            throw IOException("Another window is saving focus sessions", e)
        } catch (e: SerializationException) {
            throw IOException("Invalid focus file", e)
        }
    }

    private fun replace(value: FocusJournal) {
        val temp = Files.createTempFile(file.parent, "focus-", ".tmp")
        try {
            Files.writeString(temp, json.encodeToString(value))
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}

internal fun LocalFocusRecord.syncArgs(): Arguments? {
    if (startTime <= 0 || endTime <= startTime || duration > endTime - startTime) return null
    return recordArgs(null, duration, taskId, reward = false, endTime)?.map { (key, value) ->
        key to if (key == "start_time") startTime.toString() else value
    }
}

// The phone has no idempotency token. A previous request can have succeeded despite a lost response.
internal class FocusSync(
    private val read: suspend (String) -> List<PomodoroRecord> = { ApiServiceImpl.read(it) },
    private val add: suspend (Arguments) -> Unit = { ApiServiceImpl.callApiWithResult("add_pomodoro", it) },
) {
    suspend fun sync(
        record: LocalFocusRecord, onExisting: () -> Unit = {}, sameConnection: () -> Boolean,
    ): Boolean {
        val args = record.syncArgs() ?: return false
        when (lookup(record, sameConnection)) {
            Lookup.INCOMPLETE -> return false
            Lookup.FOUND -> {
                onExisting()
                return true
            }
            Lookup.ABSENT -> add(args)
        }
        return sameConnection()
    }

    enum class Lookup { FOUND, ABSENT, INCOMPLETE }

    suspend fun lookup(record: LocalFocusRecord, sameConnection: () -> Boolean): Lookup {
        val range = "time_range_start=${record.startTime - 1}&time_range_end=${record.endTime}"
        var offset = 0
        val seen = mutableSetOf<Long>()
        while (sameConnection()) {
            val page = read("/pomodoro_records?$range&limit=100&offset=$offset")
            if (!sameConnection()) return Lookup.INCOMPLETE
            if (page.any { it.startTime == record.startTime && it.endTime == record.endTime &&
                    it.duration == record.duration }) return Lookup.FOUND
            if (page.size < 100) return Lookup.ABSENT
            if (!seen.addAll(page.mapNotNull { it.id })) return Lookup.INCOMPLETE
            offset += page.size
        }
        return Lookup.INCOMPLETE
    }
}

internal class DesktopFocusStore(
    private val scope: CoroutineScope,
    private val endpoint: () -> String?,
    private val file: FocusFile = FocusFile(),
    private val sync: FocusSync = FocusSync(),
) {
    var journal by mutableStateOf<FocusJournal?>(null)
        private set
    var readFailed by mutableStateOf(false)
        private set
    var writeFailed by mutableStateOf(false)
        private set
    var sending by mutableStateOf<Set<String>>(emptySet())
        private set
    var failed by mutableStateOf<Set<String>>(emptySet())
        private set
    var autoTarget by mutableStateOf<String?>(null)
        private set
    var completedCountdown = false
        private set
    private var wakeup: Job? = null
    private var saving: Job? = null
    private val writing = Mutex()
    private var stored: FocusJournal? = null

    init { restore() }

    fun restore() {
        if (journal != null) return
        readFailed = false
        scope.launch {
            val value = try {
                file.load()
            } catch (_: IOException) {
                null
            } catch (_: SerializationException) {
                null
            } catch (_: SecurityException) {
                null
            }
            if (value == null) readFailed = true
            else {
                stored = value
                journal = value
                schedule(value.timer)
            }
        }
    }

    fun setAuto(enabled: Boolean) {
        autoTarget = if (enabled) endpoint() else null
    }

    private fun update(value: FocusJournal) {
        val previous = journal ?: return
        if (previous.timer != value.timer) {
            completedCountdown = previous.timer.autoFinish(System.currentTimeMillis()) != null
        }
        journal = value
        if (previous.timer != value.timer) schedule(value.timer)
        if (saving?.isActive != true) saving = scope.launch { flush() }
    }

    // Serialize disk writes and coalesce intermediate edits. Network work never holds this mutex.
    suspend fun flush(): Boolean = writing.withLock {
        while (true) {
            val current = journal ?: break
            if (current === stored) break
            try {
                file.write(current)
                stored = current
                writeFailed = false
            } catch (_: IOException) {
                writeFailed = true
                break
            } catch (_: SecurityException) {
                writeFailed = true
                break
            }
        }
        !writeFailed
    }

    fun retrySave() { scope.launch { flush() } }

    private fun schedule(timer: DesktopTimer) {
        wakeup?.cancel()
        if (!timer.running || timer.mode != TimerMode.DOWN) return
        wakeup = scope.launch {
            while (journal?.timer == timer) {
                val now = System.currentTimeMillis()
                val finished = timer.autoFinish(now)
                if (finished != null) {
                    finish(timer, finished.first, finished.second)
                    break
                }
                delay((timer.target - timer.elapsed(now)).coerceIn(250L, 1000L))
            }
        }
    }

    fun change(previous: DesktopTimer, next: DesktopTimer) {
        val current = journal ?: return
        if (current.timer != previous) return
        val selected = if (next.taskId != previous.taskId) next.copy(taskSource = next.taskId?.let { endpoint() }) else next
        update(current.copy(timer = selected))
    }

    fun finish(previous: DesktopTimer, next: DesktopTimer, record: LocalFocusRecord?) {
        val current = journal ?: return
        if (!previous.active || current.timer != previous) return
        val entry = record?.let { FocusEntry(it, id = "timer-${it.startTime}") }
        update(current.copy(timer = next, entries = if (entry == null) current.entries else listOf(entry) + current.entries))
        // A linked record may complete a timed task. The user reviews those syncs individually.
        if (entry != null && record.taskId == null && autoTarget != null && autoTarget == endpoint()) send(entry.id)
    }

    fun add(record: LocalFocusRecord) {
        val current = journal ?: return
        val local = if (record.taskId != null) record.copy(source = endpoint()) else record
        update(current.copy(entries = listOf(FocusEntry(local)) + current.entries))
    }

    fun remove(id: String) {
        val current = journal ?: return
        if (id in sending) return
        update(current.copy(entries = current.entries.filterNot { it.id == id }))
        failed = failed - id
    }

    fun canLink(record: LocalFocusRecord, tasks: List<net.lifeupapp.app.ui.component.PickerOption>): Boolean =
        record.taskId != null && record.source != null && record.source == endpoint() &&
            record.taskName.isNotBlank() && tasks.any { it.id == record.taskId && it.name == record.taskName }

    fun send(id: String, withTask: Boolean = false) {
        val target = endpoint() ?: return
        val entry = journal?.entries?.find { it.id == id } ?: return
        if (entry.synced || id in sending || entry.record.syncArgs() == null) return
        val record = if (withTask) entry.record else entry.record.copy(taskId = null)
        if (withTask && (record.taskId == null || record.source != target || record.taskName.isBlank())) return
        if (journal?.entries?.any { it.id in sending &&
                it.record.startTime == record.startTime && it.record.endTime == record.endTime &&
                it.record.duration == record.duration } == true) return
        sending = sending + id
        failed = failed - id
        scope.launch {
            try {
                var taskUnverified = false
                val ok = flush() && request {
                    val matches = !withTask || ApiServiceImpl.getAllTasks().any {
                        it.id == record.taskId && it.name == record.taskName
                    }
                    matches && sync.sync(record, onExisting = { taskUnverified = withTask }) { target == endpoint() }
                }.getOrNull() == true
                if (ok) {
                    val current = journal ?: return@launch
                    update(current.copy(entries = current.entries.map {
                        if (it.id == id) it.copy(synced = true, taskUnverified = taskUnverified) else it
                    }))
                } else {
                    failed = failed + id
                }
            } finally {
                sending = sending - id
            }
        }
    }
}
