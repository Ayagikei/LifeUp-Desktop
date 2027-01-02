package net.lifeupapp.app.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.net.HttpResponse
import okhttp3.*
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal enum class CloudChange {
    Tasks, History, Shop, Synthesis, Achievements, Feelings, Timer, Records, Wallet, Skills, Recheck
}

private fun parseObject(text: String): JsonObject? = try {
    json.parseToJsonElement(text) as? JsonObject
} catch (_: SerializationException) {
    null
}

internal fun cloudCursor(text: String): Long? {
    val envelope = parseObject(text) ?: return null
    if ((envelope["code"] as? JsonPrimitive)?.intOrNull != HttpResponse.SUCCESS) return null
    val data = envelope["data"] as? JsonObject ?: return null
    if (data["broadcasts"] != JsonPrimitive(true) || data["eventWs"] != JsonPrimitive(true)) return null
    return (data["latestId"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 }
}

private val rewards = setOf(CloudChange.Wallet, CloudChange.Skills)
private val inventory = setOf(CloudChange.Shop, CloudChange.Synthesis)

internal class CloudSequence(private var last: Long) {
    // Only the sequence and known action names can invalidate reads. Never interpret extras.
    fun accept(text: String): Set<CloudChange> {
        val event = parseObject(text) ?: return emptySet()
        val id = (event["id"] as? JsonPrimitive)?.longOrNull ?: return emptySet()
        if (id == 1L && last > 1L) {
            // The phone can restart between the HTTP snapshot and WebSocket upgrade.
            last = id
            return setOf(CloudChange.Recheck)
        }
        if (id <= last) return emptySet()
        val gap = id != last + 1
        last = id
        if (gap) return setOf(CloudChange.Recheck)
        return when ((event["action"] as? JsonPrimitive)?.contentOrNull) {
            "app.lifeup.task.complete", "app.lifeup.task.overdue", "app.lifeup.task.giveup" ->
                rewards + CloudChange.Tasks + CloudChange.History
            "app.lifeup.achievement.unlock" -> rewards + CloudChange.Achievements
            "app.lifeup.achievement.condition.unlock" -> setOf(CloudChange.Achievements)
            "app.lifeup.item.purchase", "app.lifeup.item.use", "app.lifeup.synthesis.complete" ->
                inventory + rewards
            "app.lifeup.item.reward", "app.lifeup.item.countdown.start",
            "app.lifeup.item.countdown.stop", "app.lifeup.item.countdown.complete" -> inventory
            "app.lifeup.level.up", "app.lifeup.level.down" -> setOf(CloudChange.Skills)
            "app.lifeup.feelings.add" -> setOf(CloudChange.Feelings)
            "app.lifeup.pomodoro.complete", "app.lifeup.timing.complete" ->
                rewards + CloudChange.Timer + CloudChange.Records
            "app.lifeup.pomodoro.start", "app.lifeup.pomodoro.pause", "app.lifeup.pomodoro.stop",
            "app.lifeup.timing.start", "app.lifeup.timing.pause", "app.lifeup.timing.abandon" ->
                setOf(CloudChange.Timer)
            else -> emptySet()
        }
    }
}

private suspend fun probe(request: Request): Long? = suspendCancellableCoroutine { continuation ->
    val call = OkHttpClientHolder.okHttpClient.newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            try {
                val cursor = response.use {
                    if (it.code in 500..599) throw IOException()
                    if (it.isSuccessful) it.body?.string()?.let(::cloudCursor) else null
                }
                continuation.resume(cursor)
            } catch (e: IOException) {
                continuation.resumeWithException(e)
            }
        }
    })
}

private fun stream(request: Request, after: Long) = callbackFlow<Set<CloudChange>> {
    val client = OkHttpClientHolder.okHttpClient.newBuilder().pingInterval(30, TimeUnit.SECONDS).build()
    val sequence = CloudSequence(after)
    val socket = client.newWebSocket(request, object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val changes = sequence.accept(text)
            // Recover from a slow consumer just like a disconnected stream.
            if (changes.isNotEmpty() && trySend(changes).isFailure) close()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (response != null && response.code in 200..499) close(UnsupportedEvents()) else close()
        }
    })
    awaitClose { socket.cancel() }
}

private class UnsupportedEvents : IOException()

internal class CloudSession(private val generation: Long) {
    private var supported = true
    private var reconnect = false

    suspend fun listen(refresh: (Set<CloudChange>) -> Unit) = coroutineScope {
        if (!supported || generation != OkHttpClientHolder.generation) return@coroutineScope
        val request = Request.Builder().url(OkHttpClientHolder.host + "/events").build()
        val pending = mutableSetOf<CloudChange>()
        var batch: Job? = null
        fun enqueue(changes: Set<CloudChange>) {
            pending.addAll(changes)
            if (batch?.isActive == true) return
            batch = launch {
                delay(500)
                if (generation == OkHttpClientHolder.generation) refresh(pending.toSet())
                pending.clear()
            }
        }
        for (attempt in 0..3) {
            if (attempt > 0) delay(1_000L shl (attempt - 1))
            if (generation != OkHttpClientHolder.generation) break
            try {
                val cursor = probe(request)
                if (generation != OkHttpClientHolder.generation) break
                if (reconnect) enqueue(setOf(CloudChange.Recheck))
                if (cursor == null) {
                    supported = false
                    break
                }
                reconnect = true
                val url = request.url.newBuilder().addQueryParameter("after", cursor.toString()).build()
                stream(request.newBuilder().url(url).build(), cursor).collect(::enqueue)
            } catch (_: UnsupportedEvents) {
                supported = false
                break
            } catch (_: IOException) {
                // The first probe can time out too. Only an explicit opt-out stops future probes.
                continue
            }
        }
    }
}

internal class CloudPage(val interests: Set<CloudChange>) {
    var pending by mutableStateOf(emptySet<CloudChange>())
    var holds by mutableIntStateOf(0)
}

internal class CloudEvents {
    var page: CloudPage? = null
    private var walletPending = false

    fun showWallet(global: AppStoreImpl) {
        if (walletPending && CloudChange.Wallet !in page?.interests.orEmpty() &&
            CloudChange.Shop !in page?.interests.orEmpty()) global.fetchCoin()
        walletPending = false
    }

    fun dispatch(changes: Set<CloudChange>, global: AppStoreImpl, showGrowth: Boolean) {
        val all = CloudChange.Recheck in changes
        val affected = page?.takeIf { all || it.interests.any(changes::contains) }
        if (affected != null) affected.pending += changes
        // Status reloads both sidebar values itself. Shop reloads its own wallet.
        val interests = affected?.interests.orEmpty()
        if (CloudChange.Skills in interests) return
        if ((all || CloudChange.Wallet in changes) && CloudChange.Shop !in interests) {
            if (showGrowth) global.fetchCoin() else walletPending = true
        }
        if (all || CloudChange.Skills in changes) {
            if (showGrowth) global.skillDirectory.request(refresh = true) else global.skillDirectory.invalidate()
        }
    }
}

internal val LocalCloudEvents = staticCompositionLocalOf<CloudEvents?> { null }

@Composable
internal fun ObserveCloudEvents(showGrowth: Boolean) {
    val events = LocalCloudEvents.current ?: return
    val global = AppStore.current
    val growth by rememberUpdatedState(showGrowth)
    val generation = OkHttpClientHolder.generation
    val session = remember(generation) { CloudSession(generation) }
    if (global.isReadyToCall && LocalWindowInfo.current.isWindowFocused) {
        if (showGrowth) LaunchedEffect(events) { events.showWallet(global) }
        LaunchedEffect(session) { session.listen { events.dispatch(it, global, growth) } }
    }
}

@Composable
internal fun OnCloudChange(vararg interests: CloudChange, busy: Boolean, refresh: (Set<CloudChange>) -> Unit) {
    val events = LocalCloudEvents.current ?: return
    val page = remember(events) { CloudPage(interests.toSet()) }
    DisposableEffect(page) {
        events.page = page
        onDispose { if (events.page === page) events.page = null }
    }
    if (!busy && page.holds == 0 && page.pending.isNotEmpty() && LocalWindowInfo.current.isWindowFocused) {
        SideEffect {
            val changes = page.pending
            page.pending = emptySet()
            refresh(changes)
        }
    }
}

@Composable
internal fun DeferCloudRefresh() {
    val events = LocalCloudEvents.current ?: return
    DisposableEffect(events) {
        val page = events.page
        if (page != null) page.holds++
        onDispose { if (page != null) page.holds-- }
    }
}
