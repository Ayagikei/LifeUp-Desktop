package net.lifeupapp.app.service

import kotlinx.coroutines.*
import java.io.DataInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal const val PAIR_SECONDS = 120

// Single-use, local-only address exchange. No API token is sent by either side.
internal class DesktopPairing(private val local: Inet4Address) {
    private val random = SecureRandom()
    private val key = ByteArray(16).also(random::nextBytes)

    private fun payload(port: Int): String {
        val nonce = key.joinToString("") { "%02x".format(it) }
        return "lifeupcloud://pair?v=1&ip=${local.hostAddress}&port=$port&nonce=$nonce"
    }

    suspend fun listen(ready: (String) -> Unit): MdnsServiceDiscovery.IpAndPort? = withContext(Dispatchers.IO) {
        require(local.isSiteLocalAddress)
        ServerSocket().use { listener ->
            listener.bind(InetSocketAddress(local, 0), 4)
            listener.soTimeout = 400
            val deadline = System.nanoTime() + PAIR_SECONDS * 1_000_000_000L
            withContext(Dispatchers.Main) { ready(payload(listener.localPort)) }
            while (isActive && System.nanoTime() < deadline) {
                val peer = try { listener.accept() } catch (_: SocketTimeoutException) { continue }
                try {
                    val finishBy = minOf(deadline, System.nanoTime() + 3_000_000_000L)
                    val result = peer.use { accept(it, finishBy) }
                    if (result != null) return@withContext result
                } catch (_: IOException) {
                    // A disconnected peer does not invalidate the displayed invitation.
                }
            }
            null
        }
    }

    private suspend fun accept(peer: Socket, deadline: Long): MdnsServiceDiscovery.IpAndPort? {
        val address = peer.inetAddress as? Inet4Address ?: return null

        if (!address.isSiteLocalAddress) return null
        peer.soTimeout = 1500
        val challenge = ByteArray(16).also(random::nextBytes)
        val output = peer.getOutputStream()
        output.write("LUP1".toByteArray(Charsets.US_ASCII))
        output.write(challenge)
        output.flush()
        val input = DataInputStream(peer.getInputStream())
        val port = input.readUnsignedShort()

        if (port !in 1024..65535) return null
        val proof = ByteArray(32)
        for (i in proof.indices) {
            currentCoroutineContext().ensureActive()
            if (System.nanoTime() >= deadline) return null
            peer.soTimeout = ((deadline - System.nanoTime()) / 1_000_000L).coerceIn(1L, 1500L).toInt()
            proof[i] = input.readByte()
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(challenge)
        mac.update(address.address)
        mac.update((port shr 8).toByte())
        mac.update(port.toByte())
        val matches = MessageDigest.isEqual(mac.doFinal(), proof)

        if (!matches || System.nanoTime() >= deadline) return null
        currentCoroutineContext().ensureActive()
        output.write(1)
        output.flush()
        return MdnsServiceDiscovery.IpAndPort(address.hostAddress, port.toString())
    }
}
