package net.lifeupapp.app.service

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.*
import net.lifeupapp.app.service.MdnsServiceDiscovery.IpAndPort
import java.io.IOException
import java.util.logging.Logger
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceListener

private const val TYPE = "_lifeup._tcp.local."
private val log = Logger.getLogger("MdnsServiceDiscovery")

class MdnsServiceDiscovery internal constructor(
    private val interfaces: () -> Set<LanBinding>,
    private val browse: suspend (LanBinding, (CloudEvent) -> Unit) -> Unit,
    private val refreshMillis: Long = 3000L,
) {
    constructor() : this({ lanBindings(multicast = true) }, ::listen)

    data class IpAndPort(val ip: String, val port: String) {
        override fun toString() = "$ip:$port"
    }

    val ipAndPorts = mutableStateMapOf<String, IpAndPort>()
    @Volatile private var session: Job? = null

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (session?.isActive == true) return
        val job = scope.launch(Dispatchers.Main, start = CoroutineStart.LAZY) {
            val workers = mutableMapOf<LanBinding, Job>()
            val directory = CloudDirectory()
            fun publish() {
                val next = directory.endpoints().associateBy { it.toString() }
                ipAndPorts.keys.toList().filterNot(next::containsKey).forEach { ipAndPorts.remove(it) }
                ipAndPorts.putAll(next)
            }
            ipAndPorts.clear()
            try {
                while (isActive) {
                    val current = withContext(Dispatchers.IO) { interfaces() }
                    for (binding in workers.keys.toList()) {
                        if (binding !in current || workers[binding]?.isActive != true) {
                            workers.remove(binding)?.cancel()
                            directory.forget(binding)
                            publish()
                        }
                    }
                    for (binding in current) {
                        if (binding in workers) continue
                        workers[binding] = launch(Dispatchers.IO) {
                            try {
                                browse(binding) { event ->
                                    // A callback belongs to this binding's job, never a later session.
                                    launch(Dispatchers.Main) {
                                        directory.applyEvent(binding, event)
                                        publish()
                                    }
                                }
                            } catch (_: IOException) {
                                log.warning("mDNS unavailable on interface ${binding.index}")
                            } catch (_: SecurityException) {
                                log.warning("mDNS access denied on interface ${binding.index}")
                            }
                        }
                    }
                    delay(refreshMillis)
                }
            } finally {
                workers.values.forEach { it.cancel() }
                if (session === coroutineContext.job) ipAndPorts.clear()
            }
        }
        session = job
        job.start()
    }

    @Synchronized
    fun stop() {
        session?.cancel()
    }
}

internal enum class CloudEventKind { ADDED, RESOLVED, REMOVED }

internal data class CloudEvent(
    val kind: CloudEventKind,
    val name: String,
    val host: String = "",
    val addresses: List<String> = emptyList(),
    val txtAddress: String? = null,
    val txtPort: String? = null,
    val srvPort: Int = 0,
) {
    fun endpoints(): Set<IpAndPort> {
        // Older Cloud versions advertised a temporary SRV port and the real HTTP port in TXT.
        val port = txtPort?.toIntOrNull()?.takeIf { it in 1..65535 }
            ?: srvPort.takeIf { it in 1..65535 } ?: return emptySet()
        val ips = addresses.mapNotNull(::privateIpv4).ifEmpty { listOfNotNull(privateIpv4(txtAddress)) }
        return ips.mapTo(mutableSetOf()) { IpAndPort(it.hostAddress, port.toString()) }
    }
}

// Main-thread confined. One phone may be visible on several links, and different phones can share a name.
internal class CloudDirectory {
    private data class Source(val binding: LanBinding, val name: String)
    private val services = mutableMapOf<Source, MutableMap<String, Set<IpAndPort>>>()

    fun applyEvent(binding: LanBinding, event: CloudEvent) {
        if (!event.name.startsWith("lifeup_cloud", ignoreCase = true)) return
        val source = Source(binding, event.name.lowercase())
        val host = event.host.lowercase().trimEnd('.')
        when (event.kind) {
            CloudEventKind.ADDED -> {
                val hosts = services.getOrPut(source) { mutableMapOf() }
                hosts.entries.removeAll { it.value.isEmpty() && (host.isEmpty() || host == it.key) }
            }
            CloudEventKind.RESOLVED -> {
                val hosts = services[source] ?: return
                if (hosts[host]?.isEmpty() == true) return
            }
            CloudEventKind.REMOVED -> {
                val hosts = services[source] ?: return
                val removed = event.endpoints()
                for ((server, endpoints) in hosts) {
                    if (host.isNotEmpty() && server != host) continue
                    if (removed.isNotEmpty() && endpoints.none { it in removed }) continue
                    // Ignore a late resolution while another device still shares this instance name.
                    hosts[server] = emptySet()
                }
                if (hosts.values.all { it.isEmpty() }) services.remove(source)
                return
            }
        }
        val endpoints = event.endpoints()
        if (endpoints.isNotEmpty()) {
            val hosts = services.getValue(source)
            if (host.isNotEmpty()) hosts.remove("")
            hosts[host] = endpoints
        }
    }

    fun forget(binding: LanBinding) {
        services.keys.removeAll { it.binding == binding }
    }

    fun endpoints(): Set<IpAndPort> = services.values.flatMap { it.values.flatten() }.toSet()
}

private suspend fun listen(binding: LanBinding, emit: (CloudEvent) -> Unit) {
    JmDNS.create(binding.address).use { dns ->
        currentCoroutineContext().ensureActive()
        val listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) = send(event, CloudEventKind.ADDED)
            override fun serviceRemoved(event: ServiceEvent) = send(event, CloudEventKind.REMOVED)
            override fun serviceResolved(event: ServiceEvent) = send(event, CloudEventKind.RESOLVED)

            private fun send(event: ServiceEvent, kind: CloudEventKind) {
                val info = event.info
                emit(CloudEvent(
                    kind, event.name, info?.server.orEmpty(),
                    info?.inet4Addresses.orEmpty().map { it.hostAddress },
                    info?.getPropertyString("ipv4"), info?.getPropertyString("port"), info?.port ?: 0
                ))
            }
        }
        try {
            // JmDNS installs a persistent ServiceCollector for the type and resolves every addition.
            dns.addServiceListener(TYPE, listener)
            awaitCancellation()
        } finally {
            dns.removeServiceListener(TYPE, listener)
        }
    }
}
