package net.lifeupapp.app

import kotlinx.coroutines.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.CloudSequence
import net.lifeupapp.app.ui.CloudSession
import net.lifeupapp.app.ui.cloudCursor
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64

private const val ready = """{"code":200,"data":{"eventWs":true,"broadcasts":true,"latestId":7,"events":[{"id":1}]}}"""

internal suspend fun cloudEventChecks() {
    check(cloudCursor(ready) == 7L)
    for (unsupported in listOf("invalid", "{}", ready.replace("200", "500"),
            ready.replace("true", "false"), ready.replace("broadcasts", "other"),
            ready.replace("eventWs", "other"), ready.replace(":7", ":-1"))) {
        check(cloudCursor(unsupported) == null)
    }
    val sequence = CloudSequence(7)
    fun event(id: Int, action: String) =
        sequence.accept("""{"id":$id,"action":"app.lifeup.$action","extras":{"url":"lifeup://api/delete"}}""")
    check(sequence.accept("[]").isEmpty())
    check(event(7, "task.complete").isEmpty())
    check(event(8, "task.complete") == setOf(CloudChange.Tasks, CloudChange.History, CloudChange.Wallet, CloudChange.Skills))
    check(event(8, "item.use").isEmpty())
    check(event(9, "untrusted").isEmpty())
    check(event(10, "feelings.add") == setOf(CloudChange.Feelings))
    check(event(12, "item.purchase") == setOf(CloudChange.Recheck))
    check(event(13, "item.use").containsAll(listOf(CloudChange.Shop, CloudChange.Synthesis)))
    check(event(14, "pomodoro.start") == setOf(CloudChange.Timer))
    check(CloudChange.Records in event(15, "timing.complete"))
    check(CloudChange.Achievements in event(16, "achievement.unlock"))
    check(event(17, "level.up") == setOf(CloudChange.Skills))
    checkStream()
}

private suspend fun checkStream() = coroutineScope {
    ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
        server.soTimeout = 8000
        OkHttpClientHolder.connect("http://127.0.0.1:${server.localPort}".toHttpUrl(), "events-test")
        val session = CloudSession(OkHttpClientHolder.generation)
        val peer = async(Dispatchers.IO) {
            // A real HTTP upgrade exercises authentication on both requests. After the abrupt
            // disconnect, the next probe simulates a restarted phone with broadcasts disabled.
            repeat(4) { index ->
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.getInputStream().bufferedReader()
                    val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                    check(headers.any { it.equals("Authorization: events-test", ignoreCase = true) })
                    val output = socket.getOutputStream()
                    if (index == 0) {
                        check(headers.first() == "GET /events HTTP/1.1")
                        output.write("HTTP/1.1 503 Busy\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    } else if (index != 2) {
                        check(headers.first() == "GET /events HTTP/1.1")
                        val body = if (index == 1) ready else ready.replace("true", "false")
                        output.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: ${body.length}\r\n\r\n$body").toByteArray())
                    } else {
                        check(headers.first() == "GET /events?after=7 HTTP/1.1")
                        val key = headers.single { it.startsWith("Sec-WebSocket-Key:", true) }.substringAfter(':').trim()
                        val challenge = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()
                        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(challenge))
                        output.write(("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\n" +
                            "Upgrade: websocket\r\nSec-WebSocket-Accept: $accept\r\n\r\n").toByteArray())
                        for (id in 8..12) {
                            val frame = """{"id":$id,"action":"app.lifeup.task.complete"}""".toByteArray()
                            output.write(byteArrayOf(0x81.toByte(), frame.size.toByte()) + frame)
                        }
                    }
                    output.flush()
                }
            }
        }
        val batches = mutableListOf<Set<CloudChange>>()
        withTimeout(10_000) {
            session.listen { batches.add(it) }
            peer.await()
            session.listen { error("Disabled events must not reconnect") }
        }
        check(batches.size == 2)
        check(CloudChange.Tasks in batches.first())
        check(batches.last() == setOf(CloudChange.Recheck))
    }
}
