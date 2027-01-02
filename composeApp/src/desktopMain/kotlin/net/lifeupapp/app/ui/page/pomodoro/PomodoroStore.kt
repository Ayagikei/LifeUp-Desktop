package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.PhoneRejection
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.component.PickerOption
import net.lifeupapp.app.ui.page.status.request

internal fun Throwable.isTimerAuthFailure(): Boolean =
    this is HttpException && (error == ApiError.AuthenticationError || error == ApiError.UnknownError(403))

internal fun timerPollDelay(remote: Boolean, running: Boolean, failures: Int, authFailed: Boolean): Long? = when {
    !remote || authFailed -> null
    failures > 0 -> (4_000L shl (failures - 1).coerceAtMost(4)).coerceAtMost(60_000L)
    running -> 2_000L
    else -> 15_000L
}

// An uncertain write belongs to this phone even if the page or its connection is recreated.
internal class ManualAddsByPhone(private val sync: FocusSync = FocusSync()) {
    private val phones = mutableMapOf<Pair<String, String>, ManualAdds>()

    fun forPhone(host: String, port: String) = phones.getOrPut(host to port) { ManualAdds(sync) }
}

// Older phones only expose the time span. Newer ones can distinguish task and reward intent.
internal class ManualAdds(private val sync: FocusSync = FocusSync()) {
    private val pending = mutableStateMapOf<LocalFocusRecord, FocusSync.Lookup>()

    private data class Submission(val record: LocalFocusRecord, val reward: Boolean)
    private val pendingIds = mutableStateMapOf<Submission, String>()

    private fun submission(args: Arguments): Submission {
        val fields = args.toMap()
        return Submission(span(args).copy(taskId = fields["task_id"]?.toLongOrNull()),
            fields["reward_tomatoes"].toBoolean())
    }

    fun keyedPending(args: Arguments) = submission(args) in pendingIds

    suspend fun submitKeyed(args: Arguments, add: suspend (Arguments) -> Reply): Reply {
        val key = submission(args)
        val id = pendingIds.getOrPut(key) { java.util.UUID.randomUUID().toString() }
        val reply = add(args + ("client_record_id" to id))
        if (!reply.confirmsRecord(args.toMap()["task_id"]?.toLongOrNull())) throw java.io.IOException()
        pendingIds.remove(key)
        return reply
    }

    private fun span(args: Arguments): LocalFocusRecord {
        val values = args.toMap()
        return LocalFocusRecord(values.getValue("start_time").toLong(), values.getValue("end_time").toLong(),
            values.getValue("duration").toLong())
    }

    fun status(args: Arguments) = pending[span(args)]

    suspend fun submit(args: Arguments, connected: () -> Boolean, add: suspend () -> Reply): Reply? {
        val key = span(args)
        if (key in pending) {
            val result = sync.lookup(key, connected)
            if (result != FocusSync.Lookup.ABSENT) {
                pending[key] = result
                return null
            }
        }
        pending[key] = FocusSync.Lookup.INCOMPLETE
        return add().also { pending.remove(key) }
    }
}

internal class PomodoroStore(
    private val scope: CoroutineScope,
    private val globalStore: AppStoreImpl,
    val capabilities: Set<String> = emptySet(),
    private val generation: Long = OkHttpClientHolder.generation,
) {
    private val api = ApiServiceImpl
    val manualAdds = globalStore.manualAdds.forPhone(globalStore.ip, globalStore.port)
    private val pageSize = 50
    private var poll: Job? = null
    private var recordsJob: Job? = null
    private var balanceJob: Job? = null
    private var tasksJob: Job? = null

    var timer by mutableStateOf<PhoneTimer?>(null)
        private set
    private var selection by mutableStateOf<TimerMode?>(null)
    val selectedMode get() = selection ?: TimerMode.DOWN
    var timerError by mutableStateOf<String?>(null)
        private set
    var tasks by mutableStateOf<List<PickerOption>>(emptyList())
        private set
    var taskError by mutableStateOf<String?>(null)
        private set
    var balance by mutableStateOf<TomatoBalance?>(null)
        private set
    var balanceError by mutableStateOf<String?>(null)
        private set
    var page by mutableStateOf(RecordPage())
        private set
    var loading by mutableStateOf(false)
        private set
    var pageError by mutableStateOf<String?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var startNotice by mutableStateOf<StartNotice?>(null)
        private set
    var lastResult by mutableStateOf<Reply?>(null)
        private set
    var lastApi by mutableStateOf("")
        private set

    private var remote: Boolean? = null
    private var authFailed = false
    private val online get() = generation == OkHttpClientHolder.generation && globalStore.isReadyToCall
    private val phoneVisible get() = remote == true && online

    fun showPhone(visible: Boolean) {
        if (!online || remote == visible) return
        val first = remote == null
        remote = visible
        if (first) readTasks()
        if (!visible) {
            recordsJob?.cancel()
            balanceJob?.cancel()
            loading = false
            // Stop immediately when idle. Recheck only while phone activity prevents a desktop start.
            if (first || timer?.running != null) pollStatus() else poll?.cancel()
        } else if (!authFailed) {
            if (!sending && poll?.isActive != true) {
                timer = null
                pollStatus()
            }
            loadRecords()
            readBalance()
        }
    }

    private fun stopOnAuth(failure: Throwable) {
        if (!failure.isTimerAuthFailure()) return
        authFailed = true
        poll?.cancel()
        timer = null
        timerError = failure.message.orEmpty()
    }

    fun clearMessage() {
        error = null
        startNotice = null
        lastResult = null
    }

    fun refresh() {
        if (sending || !online) return
        clearMessage()
        authFailed = false
        pollStatus()
        if (phoneVisible) {
            loadRecords()
            readBalance()
        }
        readTasks()
    }

    fun refreshFromEvent(status: Boolean, records: Boolean, tasks: Boolean) {
        if (!online || authFailed || sending) return
        if (status) pollStatus()
        if (tasks && tasksJob?.isActive != true) readTasks()
        if (records && phoneVisible) {
            if (recordsJob?.isActive != true) loadRecords()
            if (balanceJob?.isActive != true) readBalance()
        }
    }

    fun loadTasks() {
        if (authFailed) refresh() else readTasks()
    }

    private fun readTasks() {
        if (!online || authFailed) return
        tasksJob?.cancel()
        taskError = null
        tasksJob = scope.launch {
            request {
                api.getAllTasks().mapNotNull { task ->
                    task.id?.takeIf { it > 0 }?.let { PickerOption(it, task.name) }
                }.distinctBy { it.id }
            }.onSuccess { tasks = it }.onFailure {
                taskError = it.message.orEmpty()
                stopOnAuth(it)
            }
        }
    }

    fun loadBalance() {
        if (authFailed) refresh() else readBalance()
    }

    private fun readBalance() {
        if (!phoneVisible || authFailed) return
        balanceJob?.cancel()
        balanceError = null
        balanceJob = scope.launch {
            request {
                val reply = api.callApiWithResult("query", listOf("key" to "tomato")).rawData
                TomatoBalance(requireNotNull(reply.text("available")).toInt(), requireNotNull(reply.text("total")).toInt())
            }.onSuccess { balance = it }.onFailure {
                balance = null
                balanceError = it.message.orEmpty()
                stopOnAuth(it)
            }
        }
    }

    private var retryAppend = false
    fun retryPage() {
        if (authFailed) refresh() else loadRecords(retryAppend)
    }

    fun loadRecords(append: Boolean = false) {
        if (!phoneVisible || authFailed) return
        if (append && (loading || !page.more)) return
        retryAppend = append
        recordsJob?.cancel()
        val before = if (append) page else RecordPage()
        loading = true
        pageError = null
        recordsJob = scope.launch {
            val result = request { api.getPomodoroRecords(before.offset, pageSize) }
            ensureActive()
            result.onSuccess { page = before.append(it, pageSize) }
                .onFailure {
                    pageError = it.message.orEmpty()
                    stopOnAuth(it)
                }
            loading = false
        }
    }

    private fun pollStatus(immediate: Boolean = true) {
        poll?.cancel()
        if (!online || authFailed) return
        poll = scope.launch {
            var failures = 0
            if (!immediate) delay(timerPollDelay(phoneVisible, timer?.running != null, failures, authFailed) ?: return@launch)
            while (isActive && online && !authFailed) {
                val previous = timer
                val result = request { timerStatus(generation) }
                ensureActive()
                if (!online) return@launch
                if (startNotice == StartNotice.OBSERVED) startNotice = null
                result.onSuccess { reply ->
                    val current = updateTimer(reply)
                    // A delayed Activity can start after the first read. Show live state, not a stale warning.
                    if (current?.running != null && startNotice == StartNotice.UNCONFIRMED) {
                        startNotice = null
                        error = null
                    }
                    if (phoneVisible && previous != null && current != null &&
                        (previous.down == RunState.RUNNING && current.down != RunState.RUNNING ||
                            previous.up != RunState.STOPPED && current.up == RunState.STOPPED)) {
                        if (recordsJob?.isActive != true) loadRecords()
                        if (balanceJob?.isActive != true) readBalance()
                    }
                }.onFailure {
                    timer = null
                    timerError = it.message.orEmpty()
                    stopOnAuth(it)
                }
                failures = if (timer == null) failures + 1 else 0
                if (!phoneVisible && timer?.running != null && !authFailed) delay(15_000L)
                else delay(timerPollDelay(phoneVisible, timer?.running != null, failures, authFailed) ?: break)
            }
        }
    }

    private fun updateTimer(reply: Reply): PhoneTimer? {
        val current = PhoneTimer.parse(reply)
        if (current != null) {
            selection = current.displayMode(timer, selection)
            globalStore.desktopFocus.observePhone(current.running != null)
        }
        timer = current
        timerError = if (current == null) "" else null
        return current
    }

    fun selectMode(mode: TimerMode) {
        if (!sending) selection = mode
    }

    fun command(shown: PhoneTimer, mode: TimerMode, args: Arguments) {
        val action = args.first { it.first == "action" }.second
        if (timer?.allowsCommand(shown, selectedMode, mode, action) != true) return
        if (action == "start") {
            submit("pomodoro_timer", args, start = { startPhoneTimer(shown, mode, args, capabilities, generation) })
        } else send("pomodoro_timer", shown.guard(args, mode, capabilities) ?: return)
    }

    fun send(method: String, args: Arguments, done: () -> Unit = {}) = submit(method, args, done)

    private fun submit(method: String, args: Arguments, done: () -> Unit = {}, start: (suspend () -> TimerStart)? = null) {
        if (sending || !phoneVisible || authFailed) return
        sending = true
        clearMessage()
        val isTimer = method == "pomodoro_timer"
        if (isTimer) poll?.cancel()
        scope.launch {
            try {
                var notice: StartNotice? = null
                request {
                    if (start != null) start().also { notice = it.notice }.reply
                    else if (isTimer) checkNotNull(api.timerRequest(args, generation)).rawData
                    else if (method == "add_pomodoro") {
                        if (RECORD_KEY in capabilities && manualAdds.status(args) == null) {
                            manualAdds.submitKeyed(args) { api.callApiWithResult(method, it).rawData }
                        } else if (manualAdds.keyedPending(args)) {
                            throw java.io.IOException()
                        } else manualAdds.submit(args, { phoneVisible && !authFailed }) {
                            api.callApiWithResult(method, args).rawData
                        }
                    } else api.callApiWithResult(method, args).rawData
                }.onSuccess { reply ->
                    if (!online) return@onSuccess
                    if (reply == null) {
                        if (manualAdds.status(args) == FocusSync.Lookup.FOUND) {
                            loadRecords()
                            readBalance()
                        }
                        return@onSuccess
                    }
                    lastApi = method
                    startNotice = notice
                    if (notice == null) lastResult = reply
                    if (isTimer) updateTimer(reply)
                    if (!authFailed && (!isTimer || args.toMap()["action"] in setOf("skip", "abandon", "complete"))) {
                        if (method != "tomato") loadRecords()
                        readBalance()
                    }
                    done()
                }.onFailure {
                    if (!online) return@onFailure
                    if (isTimer) timer = null
                    if (start != null && it !is PhoneRejection && !it.isTimerAuthFailure()) {
                        startNotice = StartNotice.UNCONFIRMED
                    }
                    error = it.message.orEmpty()
                    stopOnAuth(it)
                }
            } finally {
                sending = false
                if (isTimer && isActive && phoneVisible) pollStatus(immediate = error != null || timer == null || startNotice == StartNotice.UNCONFIRMED)
            }
        }
    }
}
