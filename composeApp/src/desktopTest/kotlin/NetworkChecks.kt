package net.lifeupapp.app

import androidx.compose.ui.graphics.ImageBitmap
import lifeupdesktop.composeapp.generated.resources.taskx_recorded
import com.sun.net.httpserver.HttpServer
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.ui.view.IconMemory
import net.lifeupapp.app.ui.ConnectionStatus
import net.lifeupapp.app.ui.LinkState
import okhttp3.Request
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException
import net.lifeupapp.app.ui.page.save.SaveStore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.util.concurrent.ConcurrentHashMap

private suspend fun connectionChecks() {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val replies = listOf(
        Triple(200, """{"code":10001,"message":"not available","data":null}""", ConnectionStatus.APP_ACCESS),
        Triple(200, """{"code":10002,"message":"query failed","data":null}""", ConnectionStatus.APP_READ),
        Triple(200, """{"code":200,"message":"ok","data":{}}""", ConnectionStatus.APP_READ),
        Triple(401, "", ConnectionStatus.AUTH),
        Triple(403, "", ConnectionStatus.AUTH),
        Triple(503, """{"code":10003,"message":"busy","data":null}""", ConnectionStatus.BUSY),
        Triple(200, "<html>not Cloud</html>", ConnectionStatus.REPLY),
        Triple(200, """{"code":200,"message":"ok","data":{"value":0}}""", ConnectionStatus.ONLINE)
    )
    val current = java.util.concurrent.atomic.AtomicReference(replies.first())
    val probes = java.util.concurrent.atomic.AtomicInteger()
    val access = java.util.concurrent.atomic.AtomicReference("check_authorization")
    val diagnostic = java.util.concurrent.atomic.AtomicReference("""{"schemaVersion":1,"cloudVersion":40000}""")
    server.createContext("/diagnostics") { exchange ->
        exchange.use {
            val body = """{"code":200,"message":"success","data":${diagnostic.get()}}""".toByteArray()
            it.sendResponseHeaders(if (it.requestHeaders.getFirst("Authorization") == "read-test") 200 else 401, body.size.toLong())
            it.responseBody.write(body)
        }
    }
    server.createContext("/slow-body") { exchange ->
        exchange.use {
            it.sendResponseHeaders(200, 2)
            it.responseBody.write('{'.code)
            it.responseBody.flush()
            Thread.sleep(400)
        }
    }
    server.createContext("/slow") { exchange -> exchange.use { Thread.sleep(220) } }
    server.createContext("/lifeup_status") { exchange ->
        exchange.use {
            probes.incrementAndGet()
            val status = access.get()
            val body = """{"code":200,"message":"success","data":{"status":"$status"}}""".toByteArray()
            val code = when {
                it.requestHeaders.getFirst("Authorization") != "read-test" -> 401
                status == "old_cloud" -> 404
                else -> 200
            }
            it.sendResponseHeaders(code, body.size.toLong())
            it.responseBody.write(body)
        }
    }
    for (path in listOf("/items_categories", "/synthesis_categories")) {
        server.createContext(path) { exchange ->
            exchange.use {
                val rows = listOf(-1, 0, 9).joinToString { id ->
                    """{"id":$id,"name":"All lists","isAsc":true,"sort":"","order":0}"""
                }
                val body = """{"code":200,"message":"ok","data":[$rows]}""".toByteArray()
                it.sendResponseHeaders(200, body.size.toLong())
                it.responseBody.write(body)
            }
        }
    }
    server.createContext("/coin") { exchange ->
        exchange.use {
            val (status, body) = current.get()
            val bytes = body.toByteArray()
            it.sendResponseHeaders(status, bytes.size.toLong())
            it.responseBody.write(bytes)
        }
    }
    server.start()
    try {
        val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", server.address.port.toString()))
        OkHttpClientHolder.connect(origin, "read-test")
        check(ApiServiceImpl.getShopItemCategories(true).map { it.id } == listOf(0L, 9L)) { "Duplicate aggregate in shop" }
        check(ApiServiceImpl.getSynthesisCategories(true).map { it.id } == listOf(0L, 9L)) { "Duplicate aggregate in synthesis" }
        for (reply in replies) {
            current.set(reply)
            val status = ConnectionStatus.from(ApiServiceImpl.getCoin().exceptionOrNull())
            check(status == reply.third) { "Expected ${reply.third}, got $status" }
            val refined = status.diagnose()
            if (status in setOf(ConnectionStatus.APP_READ, ConnectionStatus.APP_ACCESS)) {
                check(refined == ConnectionStatus.PERMISSION && refined.http == LinkState.OK)
            } else check(status == refined)
        }
        check(probes.get() == 3)
        for ((wire, expected) in mapOf(
            "not_running" to ConnectionStatus.STOPPED,
            "not_installed" to ConnectionStatus.MISSING,
            "unknown" to ConnectionStatus.APP_ACCESS,
            "future" to ConnectionStatus.APP_ACCESS,
            "ready" to ConnectionStatus.APP_ACCESS,
            "old_cloud" to ConnectionStatus.APP_ACCESS,
        )) {
            access.set(wire)
            check(ConnectionStatus.APP_ACCESS.diagnose() == expected)
        }
        check(probes.get() == 9)
        val slow = OkHttpClientHolder.okHttpClient.newBuilder().readTimeout(80, java.util.concurrent.TimeUnit.MILLISECONDS).build()
        val timedOut = runCatching {
            slow.newCall(Request.Builder().url(origin.resolve("/slow")!!).build()).execute().close()
        }.exceptionOrNull()
        check(ConnectionStatus.from(timedOut) == ConnectionStatus.TIMEOUT) { "Wrong timeout stage: $timedOut" }
        check(ConnectionStatus.TIMEOUT.diagnose() == ConnectionStatus.APP_TIMEOUT)
        val slowBody = slow.newCall(Request.Builder().url(origin.resolve("/slow-body")!!).build())
        val bodyError = slowBody.execute().use { response ->
            check(response.code == 200)
            runCatching { ApiServiceImpl.readBalanceBody(response) }.exceptionOrNull()
        }
        check(ConnectionStatus.from(bodyError) == ConnectionStatus.TIMEOUT)
        check(ConnectionStatus.from(bodyError).diagnose() == ConnectionStatus.APP_TIMEOUT)
        diagnostic.set("{}")
        check(ConnectionStatus.TIMEOUT.diagnose() == ConnectionStatus.TIMEOUT)
        check(probes.get() == 9)
        val stale = Request.Builder().url(origin.resolve("/coin")!!)
            .tag(net.lifeupapp.app.base.SessionGuard::class.java, net.lifeupapp.app.base.SessionGuard(OkHttpClientHolder.generation))
            .build()
        OkHttpClientHolder.connect(origin, "new-test")
        check(runCatching { OkHttpClientHolder.okHttpClient.newCall(stale).execute().close() }.exceptionOrNull()
            ?.message == "Connection changed")
    } finally {
        server.stop(0)
    }
    val offline = ConnectionStatus.from(ApiServiceImpl.getCoin().exceptionOrNull())
    check(offline == ConnectionStatus.PORT && offline.provider == LinkState.UNKNOWN) { "Closed loopback port: $offline" }
    check(ConnectionStatus.from(java.net.SocketTimeoutException()) == ConnectionStatus.NETWORK)
    check(ConnectionStatus.from(java.net.ConnectException("connect timed out")) == ConnectionStatus.NETWORK)
    check(ConnectionStatus.from(java.net.UnknownHostException()) == ConnectionStatus.ADDRESS)
    check(ConnectionStatus.from(java.net.NoRouteToHostException()) == ConnectionStatus.ADDRESS)
    check(ConnectionStatus.from(IOException()) == ConnectionStatus.UNCONFIRMED)
    check(ConnectionStatus.AUTH.provider == LinkState.UNKNOWN)
    check(ConnectionStatus.APP_ACCESS.http == LinkState.OK && ConnectionStatus.APP_READ.http == LinkState.OK)
    check(ConnectionStatus.ONLINE.provider == LinkState.OK && ConnectionStatus.ONLINE.http == LinkState.OK)
}

internal suspend fun networkChecks() {
    connectionChecks()
    providerChecks()
    transferChecks()
    val hits = ConcurrentHashMap<String, Int>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
        exchange.use {
            val path = it.requestURI.path
            val count = hits.merge(path, 1, Int::plus)!!
            if (path == "/coin" && count > 2) {
                val body = when (count) {
                    3 -> """{"code":200,"message":"success","data":{}}"""
                    4 -> "bad reply"
                    else -> """{"code":200,"message":"success","data":{"value":123}}"""
                }.toByteArray()
                it.sendResponseHeaders(200, body.size.toLong())
                it.responseBody.write(body)
                return@use
            }
            val status = when {
                it.requestHeaders.getFirst("Authorization") != "local-test" -> 400
                path == "/coin" && count == 2 -> 200
                path == "/info" -> 401
                path == "/api/contentprovider" -> {
                    it.responseHeaders.set("Retry-After", "0")
                    503
                }
                path == "/data/export" -> 503
                path == "/tasks" -> 504
                else -> 502
            }
            it.sendResponseHeaders(status, -1)
        }
    }
    server.start()
    try {
        val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", server.address.port.toString()))
        OkHttpClientHolder.connect(origin, "local-test")
        val apiImages = net.lifeupapp.app.datasource.ApiServiceImpl
        val external = "https://images.example.test/gallery/first.webp?size=128"
        check(apiImages.getIconUrl(external) == external)
        val local = "content://net.lifeup.provider/files/photo%20A.webp"
        check(okhttp3.HttpUrl.Companion.run { apiImages.getIconUrl(local).toHttpUrl().pathSegments } == listOf("files", local))
        check(apiImages.getIconUrl("").isEmpty())
        fun get(path: String): Int {
            val req = Request.Builder().url(checkNotNull(origin.resolve(path))).build()
            return OkHttpClientHolder.okHttpClient.newCall(req).execute().use { it.code }
        }
        check(get("/coin") == 200 && hits["/coin"] == 2)
        val api = net.lifeupapp.app.datasource.ApiServiceImpl
        check(api.getCoin().isFailure && api.getCoin().isFailure)
        check(api.getCoin().getOrThrow() == 123L && hits["/coin"] == 5)
        check(get("/info") == 401 && hits["/info"] == 1)
        check(get("/tasks") == 504 && hits["/tasks"] == 2)
        check(get("/api/contentprovider?url=example") == 503 && hits["/api/contentprovider"] == 1)
        coroutineScope {
            var walletReads = 0
            var progressReads = 0
            val action = net.lifeupapp.app.ui.page.list.TaskAction(this, { walletReads++ }, { progressReads++ })
            action.submit("complete", listOf("id" to "5", "count" to "1"),
                lifeupdesktop.composeapp.generated.resources.Res.string.taskx_recorded) { error("write rejected") }
            withTimeout(5000) { while (action.busy) delay(10) }
            check(action.failure != null && walletReads == 1 && progressReads == 1)
            check(hits["/api/contentprovider"] == 2) { "Reconcile a lost count response without resubmitting it" }
        }
        check(get("/data/export") == 503 && hits["/data/export"] == 1)
        check(get("/unknown") == 502 && hits["/unknown"] == 1)
    } finally {
        server.stop(0)
    }
    // Legacy bridges can close the response without an explicit Connection header.
    ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { legacy ->
        val headers = mutableListOf<String?>()
        val worker = thread(isDaemon = true) {
            repeat(5) { index ->
                legacy.accept().use { peer ->
                    peer.soTimeout = 3000
                    val input = peer.getInputStream().bufferedReader()
                    val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    headers += lines.firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()
                    val reply = if (index == 0) "HTTP/1.1 503 Busy\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                        else "HTTP/1.0 200 OK\r\nContent-Length: 2\r\n\r\nOK"
                    peer.getOutputStream().write(reply.toByteArray())
                }
            }
        }
        val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", legacy.localPort.toString()))
        OkHttpClientHolder.connect(origin, "first-session")
        for (path in listOf("/info", "/coin", "/tasks", "/api/contentprovider")) {
            if (path == "/coin") {
                OkHttpClientHolder.connect(origin, "new-session")
                check(OkHttpClientHolder.okHttpClient === OkHttpClientHolder.singleRequestClient)
            }
            val request = Request.Builder().url(checkNotNull(origin.resolve(path))).build()
            OkHttpClientHolder.okHttpClient.newCall(request).execute().use { check(it.body?.string() == "OK") }
            check(OkHttpClientHolder.okHttpClient === OkHttpClientHolder.singleRequestClient) {
                "HTTP/1.0 session lost short-lived transport after $path"
            }
        }
        worker.join(3000)
        check(!worker.isAlive)
        check(headers == listOf("first-session", "first-session", "new-session", "new-session", "new-session"))
    }
    var now = 0L
    var decodes = 0
    val cache = IconMemory(128) { now }
    fun cached(session: Long, url: String = "icon") = cache.get(session, url) { decodes++; ImageBitmap(4, 4) }
    check(cached(1) === cached(1) && decodes == 1)
    check(cached(2) !== cached(1) && decodes == 2)
    now = 61_000_000_000L
    cached(1)
    check(decodes == 3)
    cached(1, "second")
    cached(2)
    check(decodes == 5)
}

private suspend fun providerChecks() {
    val received = CopyOnWriteArrayList<String>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/api/contentprovider") { exchange ->
        exchange.use {
            val body = it.requestBody.bufferedReader().use { reader -> reader.readText() }
            received.add(body)
            val status = when {
                it.requestMethod != "POST" || it.requestURI.rawQuery != null -> 400
                it.requestHeaders.getFirst("Authorization") != "test-session" -> 401
                it.requestHeaders.getFirst("Content-Type")?.substringBefore(';') != "application/json" -> 415
                received.size == 1 -> 200
                else -> 503
            }
            if (status == 503) it.responseHeaders.set("Retry-After", "0")
            val reply = """{"code":200,"message":"ok","data":[{"url":"lifeup://api/edit_task","result":{"api_result":true,"task_id":12}}]}""".toByteArray()
            it.sendResponseHeaders(status, reply.size.toLong())
            it.responseBody.write(reply)
        }
    }
    server.start()
    try {
        val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", server.address.port.toString()))
        OkHttpClientHolder.connect(origin, "test-session")
        val fields = listOf("id" to "12", "notes" to "阅读 & + ? # %\n".repeat(150),
            "skills" to "2", "skills" to "7", "words" to "")
        val updated = ApiServiceImpl.callApiWithResult("edit_task", fields)
        check(updated.rawData.getValue("task_id").jsonPrimitive.long == 12L)
        val payload = Json.parseToJsonElement(received.single()).jsonObject
        check(payload == buildJsonObject { put("url", ApiServiceImpl.buildLifeUpUrl("edit_task", fields)) })
        val purchase = ApiServiceImpl.callApi("purchase_item", listOf("id" to "1"))
        check(purchase.exceptionOrNull() is IOException && received.size == 2) { "A command must only be sent once" }
    } finally {
        server.stop(0)
    }
}

private suspend fun transferChecks() = coroutineScope {
    val attempts = ConcurrentHashMap<String, Int>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
        exchange.use {
            val path = it.requestURI.path
            val attempt = attempts.merge(path, 1, Int::plus)
            it.requestBody.use { body -> body.readBytes() }
            val status = when {
                path == "/skills" -> 401
                path == "/data/import" && attempt == 1 -> 422
                path == "/data/import" && attempt == 3 -> 200
                else -> 503
            }
            val data = when (path) {
                "/files/upload" -> """["content://provider/saved"]"""
                "/data/export" -> """{"backup_file_uri":"content://provider/saved"}"""
                "/skills" -> "[]"
                else -> JsonPrimitive("received").toString()
            }
            val body = """{"code":200,"message":"ok","data":$data}""".toByteArray()
            it.sendResponseHeaders(status, body.size.toLong())
            it.responseBody.write(body)
        }
    }
    server.start()
    val sample = Files.createTempFile("transfer-check-", ".lfbak")
    try {
        Files.writeString(sample, "sample")
        val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", server.address.port.toString()))
        OkHttpClientHolder.connect(origin, "test-session")
        val store = SaveStore(this)
        suspend fun upload(): SaveStore.Status {
            store.onImportBackup(sample.toFile())
            store.onImportBackup(sample.toFile())
            withTimeout(5_000) { while (store.status == SaveStore.Status.Busy) delay(5) }
            return store.status
        }
        check(upload() == SaveStore.Status.CannotOpen) { "A rejected handoff must not be reported as sent" }
        check(upload() == SaveStore.Status.Failed)
        check(upload() == SaveStore.Status.Sent)
        val denied = runCatching { ApiServiceImpl.getSkills() }.exceptionOrNull()
        check((denied as? HttpException)?.error == ApiError.AuthenticationError)
        check(runCatching { ApiServiceImpl.exportDataToDir(false) }.isFailure)
        check(runCatching { ApiServiceImpl.uploadFilesToUris(listOf(sample.toFile())) }.isFailure)
        check(attempts == mapOf("/data/import" to 3, "/skills" to 1, "/data/export" to 1, "/files/upload" to 1))
    } finally {
        Files.deleteIfExists(sample)
        server.stop(0)
    }
}
