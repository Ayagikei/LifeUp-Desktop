package net.lifeupapp.app

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.ui.page.item.*
import okhttp3.HttpUrl.Companion.toHttpUrl

internal suspend fun itemActionChecks() {
    val root = Files.createTempDirectory("item-actions")
    val files = ComputerBindings(root)
    val profile = "abd3301c-a61c-4065-b3c8-0bc3bd2c15ad"
    val key = ItemIdentity(profile, 7, 4321)
    val actions = listOf(ComputerAction(ComputerKind.MESSAGE, "Enjoy"), ComputerAction(ComputerKind.COUNTDOWN, "30"))
    try {
        files.save(key, actions)
        check(ComputerBindings(root).read(key) == actions)
        check(files.read(key.copy(profile = "bbd3301c-a61c-4065-b3c8-0bc3bd2c15ad")).isEmpty())
        check(files.read(key.copy(createdAt = 4322)).isEmpty() && files.read(key.copy(id = 8)).isEmpty())
        check(runCatching { files.save(key, actions + actions) }.isFailure && files.read(key) == actions)
        files.save(key, emptyList())
        check(files.read(key).isEmpty())
    } finally {
        root.toFile().deleteRecursively()
    }

    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val origin = "http://127.0.0.1:${server.address.port}".toHttpUrl()
    val calls = AtomicInteger()
    val fixture = AtomicReference("ok")
    server.createContext("/api/contentprovider") { exchange ->
        exchange.use {
            check(it.requestMethod == "POST" && it.requestHeaders.getFirst("Authorization") == "shop-test")
            val url = Json.parseToJsonElement(it.requestBody.readBytes().decodeToString()).jsonObject.getValue("url").jsonPrimitive.content
            val mode = fixture.get()
            val payload = if (url.startsWith("lifeup://api/query?")) {
                val active = if (mode == "switched") profile.replaceFirst("a", "b") else profile
                val stamp = if (mode == "reused") 4322 else 4321
                """{"api_result":true,"profile_id":"$active","item_created_at":$stamp,"item_name":"Steam"}"""
            } else {
                calls.incrementAndGet()
                check(url.startsWith("lifeup://api/use_item?") && "guarded_item_id=7" in url &&
                    "expected_profile_id=$profile" in url && "expected_item_created_at=4321" in url &&
                    "use_times=3" in url && "ui=false" in url && !Regex("[?&](name|id)=").containsMatchIn(url))
                if (mode == "lost") return@use
                """{"api_result":true,"result":0,"profile_id":"$profile","item_created_at":4321}""".let { json ->
                    when (mode) {
                        "mismatch" -> json.replace("4321", "4322")
                        "string" -> json.replace("result\":0", "result\":\"0\"")
                        "legacy" -> """{"api_result":true,"result":0}"""
                        "short" -> json.replace("result\":0", "result\":5")
                        "false" -> json.replace("true", "false")
                        "error" -> """{"api_result":false,"error_code":"profile_mismatch"}"""
                        else -> json
                    }
                }
            }
            val echoed = if (mode == "url" && url.contains("use_item")) "other" else url
            val row = """{"url":"$echoed","result":$payload}"""
            val rows = if (mode == "duplicate" && url.contains("use_item")) "$row,$row" else row
            val reply = """{"code":200,"message":"success","data":[$rows]}""".toByteArray()
            it.sendResponseHeaders(200, reply.size.toLong())
            it.responseBody.write(reply)
        }
    }
    server.start()
    try {
        OkHttpClientHolder.connect(origin, "shop-test")
        val session = ShopSession(OkHttpClientHolder.generation, profile)
        check(session.identity(7, "Steam") == key)
        check(runCatching { session.identity(7, "Another") }.isFailure)
        val ran = mutableListOf<ComputerAction>()
        suspend fun use() = session.use(key, "Steam", 3, actions) { ran.add(it); it.kind != ComputerKind.MESSAGE }
        val outcome = use()
        check(outcome.result == 0 && ran == actions && outcome.failed == listOf(actions.first()))
        for (mode in listOf("string", "lost", "legacy", "mismatch", "short", "false", "url", "duplicate", "error", "switched")) {
            fixture.set(mode)
            val before = calls.get()
            val result = runCatching { use() }
            if (mode == "short") check(result.getOrThrow().result == 5) else check(result.isFailure)
            check(ran == actions && calls.get() == before + if (mode == "switched") 0 else 1)
        }
        val original = TradeSnapshot(session, key, actions)
        val shown = net.lifeupapp.app.datasource.data.ShopItem.builder { setId(7); setName("Steam"); setOwnNumber(3) }
            .copy(effects = emptyList())
        val latest = ItemDraft(id = 7, name = "Steam", owned = "3", effects = listOf(Effect(2)))
        fixture.set("reused")
        check(runCatching { original.review(shown, 1) { latest } }.exceptionOrNull() is StaleShopItem)
        fixture.set("switched")
        val missing = TradeSnapshot(session, null, emptyList())
        check(runCatching { missing.verify(shown) }.exceptionOrNull() is StaleShopItem)
        fixture.set("ok")
        check(runCatching { original.review(shown, 1) { latest } }.exceptionOrNull() is ReviewUse)
        OkHttpClientHolder.connect(origin, "shop-test")
        val before = calls.get()
        check(runCatching { use() }.isFailure && calls.get() == before && ran == actions)
    } finally {
        server.stop(0)
    }
}
