package net.lifeupapp.app

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.ui.page.pomodoro.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

internal suspend fun timerLaunchChecks() {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val origin = "http://127.0.0.1:${server.address.port}".toHttpUrl()
    fun connect() = OkHttpClientHolder.connect(origin, "timer-test")
    val requests = CopyOnWriteArrayList<Pair<String, String>>()
    val idle = buildJsonObject {
        put("api_result", true)
        put("mode", "countdown")
        put("countdown_state", "stopped")
        put("countdown_session_id", "null")
        put("countdown_stage", "work")
        put("count_up_state", "stopped")
        put("count_up_session_id", "idle")
        put("selected_task_id", 42)
    }
    fun JsonObject.change(key: String, value: String) = JsonObject(this + (key to JsonPrimitive(value)))
    val running = idle.change("countdown_state", "running").change("countdown_session_id", "new")
    val paused = running.change("countdown_state", "paused").change("countdown_session_id", "old +/&")
    val denied = """{"api_result":false,"error_code":"background_start_not_allowed"}"""
    val ack = """{"code":200,"message":"success","data":"success"}"""
    fun envelope(entries: String) = """{"code":200,"message":"success","data":[$entries]}"""
    fun entry(url: String, result: String) = """{"url":"$url","result":$result}"""
    val respond = AtomicReference<(Int, String) -> Pair<Int, String>?>()
    server.createContext("/") { exchange ->
        exchange.use {
            check(it.requestMethod == "POST" && it.requestHeaders.getFirst("Authorization") == "timer-test")
            val body = Json.parseToJsonElement(it.requestBody.readBytes().decodeToString()).jsonObject
            check(body.keys == setOf("url"))
            val url = body.getValue("url").jsonPrimitive.content
            requests.add(it.requestURI.path to url)
            val (code, reply) = respond.get().invoke(requests.size, url) ?: return@use
            val bytes = reply.encodeToByteArray()
            it.sendResponseHeaders(code, bytes.size.toLong())
            it.responseBody.write(bytes)
        }
    }
    server.start()
    try {
        val caps = setOf("pomodoro.expected_session_id")
        val down = TimerMode.DOWN
        suspend fun attempt(
            shown: JsonObject = idle, fresh: JsonObject = shown, after: JsonObject = running,
            capabilities: Set<String> = caps, changeAt: Int = 0, launch: Pair<Int, String>? = 200 to ack,
            mode: TimerMode = down, stage: Stage? = null,
            first: (String) -> Pair<Int, String>? = { 200 to envelope(entry(it, denied)) },
        ): Result<TimerStart> {
            connect()
            requests.clear()
            respond.set { index, url ->
                if (index == changeAt) connect()
                when (index) {
                    1 -> first(url)
                    2 -> 200 to envelope(entry(url, fresh.toString()))
                    3 -> launch
                    else -> 200 to envelope(entry(url, after.toString()))
                }
            }
            return runCatching {
                startPhoneTimer(checkNotNull(PhoneTimer.parse(shown)), mode, timerArgs("start", mode, stage),
                    capabilities, OkHttpClientHolder.generation)
            }
        }
        val provider = "/api/contentprovider"
        check(attempt().getOrThrow().notice == StartNotice.OBSERVED)
        check(requests.map { it.first } == listOf(provider, provider, "/api", provider))
        check(requests[0].second.endsWith("expected_session_id=idle") && requests[0].second == requests[2].second)
        check(requests[1].second.endsWith("?action=status") && requests[1] == requests[3])
        val counting = idle.change("count_up_state", "running").change("mode", "count_up").change("count_up_session_id", "up-123")
        check(attempt(after = counting, mode = TimerMode.UP).getOrThrow().notice == StartNotice.OBSERVED)
        check(attempt(after = running.change("countdown_stage", "short_break"), stage = Stage.SHORT)
            .getOrThrow().notice == StartNotice.OBSERVED)
        check(attempt(paused, after = paused.change("countdown_state", "running")).getOrThrow().notice == StartNotice.OBSERVED)
        check(attempt(paused).getOrThrow().notice == StartNotice.UNCONFIRMED)
        check(requests[0].second == requests[2].second && "%26" in requests[2].second)
        for (after in listOf(idle, running.change("selected_task_id", "43"), running.change("mode", "count_up"),
            running.change("countdown_stage", "short_break"))) {
            check(attempt(after = after).getOrThrow().notice == StartNotice.UNCONFIRMED)
        }
        for (fresh in listOf(running, idle.change("selected_task_id", "43"), idle.change("mode", "count_up"),
            idle.change("countdown_stage", "long_break"), idle.change("count_up_state", "running"),
            idle.change("countdown_session_id", "different"), JsonObject(idle - "selected_task_id"))) {
            attempt(fresh = fresh)
            check(requests.map { it.first } == listOf(provider, provider))
        }
        attempt(paused, paused.change("selected_task_id", "43"))
        check(requests.size == 2)
        attempt(paused, paused.change("countdown_session_id", "another"))
        check(requests.size == 2)
        check(attempt(fresh = buildJsonObject { put("api_result", false) }).isFailure)
        check(requests.size == 2)
        attempt(shown = JsonObject(idle - "countdown_session_id"))
        check(requests.size == 1)
        attempt(capabilities = emptySet())
        check(requests.size == 1 && "expected_session_id" !in requests.single().second)
        for (index in 1..4) {
            check(attempt(changeAt = index).isFailure)
            check(requests.size == index)
        }
        for (reply in listOf(null, 503 to ack, 200 to ack.replace("200", "500"))) {
            check(attempt(launch = reply).getOrNull()?.notice != StartNotice.OBSERVED)
            check(requests.count { it.first == "/api" } == 1)
        }
        val accepted = attempt { 200 to envelope(entry(it, running.toString())) }.getOrThrow()
        check(accepted.notice == null && accepted.reply == running && requests.size == 1)
        val invalid = listOf<(String) -> Pair<Int, String>?>(
            { null }, { 503 to envelope(entry(it, denied)) }, { 200 to "{}" },
            { 200 to envelope(entry("wrong", denied)) },
            { 200 to envelope(entry(it, denied)).replace("200", "500") },
            { 200 to envelope(entry(it, denied.replace("background_start_not_allowed", "timer_start_failed"))) },
            { 200 to envelope(entry(it, denied) + "," + entry(it, denied)) },
            { 200 to envelope(entry(it, denied.replace("false", "\"false\""))) },
            { 200 to envelope(entry(it, denied.replace("error_code", "error_message"))) },
            { 200 to envelope(entry(it, denied.replace("false", "true"))) },
        )
        for (first in invalid) {
            attempt(first = first)
            check(requests.map { it.first } == listOf(provider))
        }
        requests.clear()
        val stale = OkHttpClientHolder.generation
        connect()
        check(runCatching { timerStatus(stale) }.isFailure && requests.isEmpty())
        respond.set { _, url -> 200 to envelope(entry(url, denied)) }
        runCatching { ApiServiceImpl.timerRequest(timerArgs("pause", down), OkHttpClientHolder.generation) }
        check(requests.map { it.first } == listOf(provider))
    } finally {
        server.stop(0)
    }
}
