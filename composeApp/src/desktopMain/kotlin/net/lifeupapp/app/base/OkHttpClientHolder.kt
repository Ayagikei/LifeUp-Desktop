package net.lifeupapp.app.base

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ConnectionPool
import okhttp3.Protocol
import java.util.concurrent.TimeUnit
import java.net.SocketException
import java.net.SocketTimeoutException
import java.io.EOFException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.io.IOException
import java.io.InputStream

object OkHttpClientHolder {
    private class Connection(val origin: HttpUrl, val token: String, @Volatile var shortLived: Boolean)

    @Volatile private var connection: Connection? = null
    val host: String get() = connection?.origin?.toString()?.removeSuffix("/").orEmpty()

    private val session = AtomicLong()
    val generation get() = session.get()

    fun connect(origin: HttpUrl, token: String) {
        val previous = connection
        connection = Connection(origin, token, previous?.origin == origin && previous.shortLived)
        session.incrementAndGet()
    }

    private fun Connection.matches(url: HttpUrl) =
        origin.scheme == url.scheme && origin.host == url.host && origin.port == url.port

    // GET also carries purchases, completions and backups. Only known read routes can be replayed.
    private val reads = Regex(
        "/(?:info|coin|tasks_categories|tasks(?:/-?\\d+)?|smart_lists/(?:daily|weekly|monthly)/tasks|" +
            "history|skills|skill_groups|items_categories|items(?:/-?\\d+)?|achievement_categories|" +
            "achievements(?:/-?\\d+)?|achievement_conditions/\\d+|feelings|synthesis|synthesis_categories|" +
            "statistics|level_defines|(?:pomodoro|exp|coin|inventory|step)_records)"
    )

    internal fun retryable(request: Request) =
        request.method == "GET" && reads.matches(request.url.encodedPath)

    // Keep redirects and their credentials away from the authenticated LAN connection.
    val publicClient = OkHttpClient.Builder().build()
    private val pooled = publicClient.newBuilder()
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request()
            val active = connection?.takeIf { it.matches(request.url) } ?: throw IOException("Connection changed")
            val read = retryable(request)
            val outgoing = request.newBuilder().apply {
                if (active.token.isNotEmpty()) header("Authorization", active.token)
                if (!read) tag(Once::class.java, Once())
            }.build()
            // Observe the protocol on both the original response and a successful read retry.
            fun send() = chain.proceed(outgoing).also { reply ->
                active.shortLived = reply.protocol == Protocol.HTTP_1_0 &&
                    !reply.header("Connection").equals("keep-alive", true)
            }
            val response = try {
                send()
            } catch (e: IOException) {
                val transient = e is SocketException || e is SocketTimeoutException || e is EOFException || e.cause is EOFException
                if (!read || !transient) throw e
                null
            }
            if (response != null && (!read || response.code !in listOf(502, 503, 504) ||
                    response.header("Retry-After") != null)) return@addInterceptor response
            response?.close()
            if (chain.call().isCanceled() || connection !== active) throw IOException("Connection changed")
            send()
        }
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            // This also covers automatic 503 follow-ups from the underlying HTTP implementation.
            if (request.tag(Once::class.java)?.started?.getAndSet(true) == true) {
                throw java.net.ProtocolException("This operation cannot be sent twice")
            }
            val response = chain.proceed(request)
            // OkHttp otherwise follows Retry-After: 0 internally, outside the read budget.
            if (response.code == 503 && response.header("Retry-After")?.toLongOrNull() == 0L)
                response.newBuilder().header("Retry-After", "1").build()
            else response
        }.build()

    // A mutation must not probe an idle socket and then be replayed on a fresh one.
    internal val singleRequestClient = pooled.newBuilder()
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .addNetworkInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Connection", "close").build())
        }.build()
    val okHttpClient get() = if (connection?.shortLived == true) singleRequestClient else pooled

    private class Once(val started: AtomicBoolean = AtomicBoolean())

    fun <T> readFile(url: String, read: (InputStream) -> T): T {
        val request = Request.Builder().url(url).build()
        val client = if (connection?.matches(request.url) == true) okHttpClient else publicClient
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty file")
            body.byteStream().buffered().use(read)
        }
    }
}
