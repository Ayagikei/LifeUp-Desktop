package net.lifeupapp.app

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import net.lifeupapp.app.service.*
import net.lifeupapp.app.service.CloudEventKind.*
import java.util.concurrent.atomic.AtomicReference

internal fun mdnsChecks() {
    fun binding(index: Int, ip: String) = LanBinding(index, checkNotNull(privateIpv4(ip)))
    val wifi = binding(1, "192.168.1.4")
    val ethernet = binding(2, "10.0.0.4")
    check(privateIpv4("172.16.1.1") != null && privateIpv4("172.31.1.2") != null)
    for (bad in listOf("169.254.0.1", "127.0.0.1", "172.32.0.1", "8.8.8.8", "224.0.0.251",
        "::1", "localhost", "192.168.1.256", "10.0.0.-1", "10.00.0.1", "10.0.0.1:2")) {
        check(privateIpv4(bad) == null)
    }
    val phone = CloudEvent(ADDED, "lifeup_cloud", "phone.local.",
        listOf("169.254.2.1", "192.168.1.9"), "192.168.1.22", "13276", 38017)
    val other = phone.copy(host = "other.local.", addresses = emptyList(), txtPort = null, srvPort = 9000)
    val a = MdnsServiceDiscovery.IpAndPort("192.168.1.9", "13276")
    val b = MdnsServiceDiscovery.IpAndPort("192.168.1.22", "9000")
    check(phone.endpoints() == setOf(a) && other.endpoints() == setOf(b))
    check(other.copy(txtAddress = "example.test").endpoints().isEmpty())
    check(other.copy(txtPort = "0", srvPort = 65536).endpoints().isEmpty())
    val directory = CloudDirectory()
    directory.applyEvent(wifi, phone.copy(name = "other_service"))
    check(directory.endpoints().isEmpty())
    directory.applyEvent(wifi, phone)
    directory.applyEvent(wifi, other)
    directory.applyEvent(ethernet, phone)
    check(directory.endpoints() == setOf(a, b))
    directory.applyEvent(wifi, phone.copy(kind = REMOVED))
    directory.applyEvent(wifi, phone.copy(kind = RESOLVED))
    directory.forget(ethernet)
    check(directory.endpoints() == setOf(b))
    directory.applyEvent(wifi, other.copy(kind = RESOLVED, srvPort = 9001))
    directory.applyEvent(wifi, other.copy(kind = REMOVED))
    check(directory.endpoints() == setOf(b.copy(port = "9001")))
    directory.applyEvent(wifi, CloudEvent(REMOVED, "lifeup_cloud"))
    directory.applyEvent(wifi, other.copy(kind = RESOLVED))
    check(directory.endpoints().isEmpty())

    // Inject both network boundaries. No interface enumeration or multicast sockets in this test.
    runBlocking {
        withTimeout(5000) {
            val networks = AtomicReference(setOf(wifi, ethernet))
            val opened = Channel<Pair<LanBinding, (CloudEvent) -> Unit>>(Channel.UNLIMITED)
            val closed = Channel<LanBinding>(Channel.UNLIMITED)
            val browser = MdnsServiceDiscovery(networks::get, { binding, emit ->
                try {
                    opened.send(binding to emit)
                    awaitCancellation()
                } finally {
                    closed.trySend(binding)
                }
            }, refreshMillis = 30)
            suspend fun expect(vararg expected: MdnsServiceDiscovery.IpAndPort) {
                withContext(Dispatchers.Main) {
                    while (browser.ipAndPorts.values.toSet() != expected.toSet()) delay(10)
                }
            }
            browser.start(this)
            browser.start(this)
            val callbacks = listOf(opened.receive(), opened.receive()).toMap()
            callbacks.getValue(wifi)(phone)
            callbacks.getValue(ethernet)(other)
            expect(a, b)
            networks.set(setOf(ethernet))
            check(closed.receive() == wifi)
            expect(b)
            networks.set(setOf(wifi, ethernet))
            val (reopened, emit) = opened.receive()
            check(reopened == wifi)
            emit(phone)
            expect(a, b)
            callbacks.getValue(wifi)(phone.copy(kind = REMOVED))
            expect(a, b)
            browser.stop()
            check(setOf(closed.receive(), closed.receive()) == setOf(wifi, ethernet))
            expect()
            browser.start(this)
            val current = listOf(opened.receive(), opened.receive()).toMap()
            emit(phone)
            current.getValue(ethernet)(other)
            expect(b)
            browser.stop()
            check(setOf(closed.receive(), closed.receive()) == setOf(wifi, ethernet))
            expect()
        }
    }
}
