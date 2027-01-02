package net.lifeupapp.app

import com.sun.net.httpserver.HttpServer
import net.lifeupapp.app.ui.page.item.ComputerAction
import net.lifeupapp.app.ui.page.item.ComputerKind.*
import net.lifeupapp.app.ui.page.item.runComputerAction
import net.lifeupapp.app.ui.page.item.valid
import net.lifeupapp.app.ui.page.item.confirmLaunch
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

internal suspend fun computerRuntimeChecks() {
    var alerts = 0
    val timer = net.lifeupapp.app.ui.page.item.ItemCountdown(60_000L) { alerts++ }
    check(timer.tick(0) == 60L && timer.tick(59_999) == 1L && alerts == 0)
    check(timer.tick(95_000) == 0L && timer.tick(96_000) == 0L && alerts == 1)
    val interactive = object : Process() {
        override fun waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit) = false
        override fun waitFor() = error("must not block on user input")
        override fun exitValue() = error("still running")
        override fun destroy() = error("must not interrupt the shortcut")
        override fun getInputStream() = error("no IO")
        override fun getOutputStream() = error("no IO")
        override fun getErrorStream() = error("no IO")
    }
    check(!confirmLaunch(interactive))
    val os = System.getProperty("os.name")
    val app = when {
        os.startsWith("Mac") -> "/Applications/Example App.app"
        os.startsWith("Windows") -> "C:\\Program Files\\Example App.exe"
        else -> "/opt/Example App/bin/example"
    }
    check(ComputerAction(APP, app).valid())
    check(ComputerAction(FILE, app.substringBeforeLast(java.io.File.separator)).valid())
    check(!ComputerAction(APP, "example --arg").valid())
    check(!ComputerAction(FILE, "../file").valid())
    check(!ComputerAction(FILE, "file:///tmp/x").valid())
    if (os.startsWith("Mac") || os.startsWith("Windows")) check(!ComputerAction(APP, "$app --arg").valid())
    check(ComputerAction(SHORTCUT, "Home lights").valid() == os.startsWith("Mac"))
    check(!ComputerAction(SHORTCUT, "--help").valid())
    check(ComputerAction(MESSAGE, "Hello\nworld").valid())
    check(!ComputerAction(MESSAGE, "  ").valid())
    check(ComputerAction(COUNTDOWN, "25").valid())
    for (minutes in listOf("0", "-1", "+1", "1.5", " 1", "2147483648")) {
        check(!ComputerAction(COUNTDOWN, minutes).valid())
    }
    val appLink = "obsidian://open?vault=Work&file=A%20B"
    check(ComputerAction(LINK, appLink).valid())
    check(ComputerAction(WEB, "https://example.test/page?q=1").valid())
    check(ComputerAction(WEB, "http://localhost:8080/").valid())
    for (url in listOf(appLink, "file:///tmp/x", "https://user@host/", "https://host:65536", "http:///")) {
        check(!ComputerAction(WEB, url).valid())
    }
    for (url in listOf("https://example.test", "custom://host", "[link]($appLink)", "prefix $appLink", "$appLink suffix")) {
        check(!ComputerAction(LINK, url).valid())
    }
    check(ComputerAction(WEBHOOK, "http://[::1]:8765/test").valid())
    for (url in listOf(
        "https://127.0.0.1", "http://localhost", "http://127.1", "http://127.0.0.2", "http://[::]",
        "http://127.0.0.1.example.test", "http://127.0.0.1@remote", "http://user:pass@127.0.0.1",
        "http://@127.0.0.1", "http://127.0.0.1:0", "http://127.0.0.1:65536", "http://127.0.0.1/#fragment",
    )) check(!ComputerAction(WEBHOOK, url).valid()) { url }

    val requests = CopyOnWriteArrayList<String>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val origin = "http://127.0.0.1:${server.address.port}"
    server.createContext("/") { exchange ->
        val headers = exchange.requestHeaders
        val anonymous = listOf("Authorization", "Proxy-Authorization", "Cookie").none { headers.containsKey(it) }
        requests += "${exchange.requestMethod} ${exchange.requestURI} $anonymous"
        exchange.requestBody.close()
        val status = when (exchange.requestURI.path) {
            "/redirect" -> 307.also { exchange.responseHeaders.add("Location", "$origin/unexpected") }
            "/retry" -> 503.also { exchange.responseHeaders.add("Retry-After", "0") }
            "/auth" -> 401.also { exchange.responseHeaders.add("WWW-Authenticate", "Basic realm=local") }
            else -> 204
        }
        exchange.sendResponseHeaders(status, -1)
        exchange.close()
    }
    server.start()
    try {
        val routes = listOf("/ok?q=A%20B", "/redirect", "/retry", "/auth")
        for (route in routes) {
            check(runComputerAction(ComputerAction(WEBHOOK, origin + route)) == (route == routes.first()))
        }
        check(requests == routes.map { "POST $it true" }) { requests }
    } finally {
        server.stop(0)
    }
}
