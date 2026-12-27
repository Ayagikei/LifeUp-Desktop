package net.lifeupapp.app.service

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.util.logging.Logger

internal data class LanBinding(val index: Int, val address: Inet4Address)

private val log = Logger.getLogger("LanInterfaces")

// RFC 1918 only. TXT hints are untrusted strings and must never trigger name resolution.
internal fun privateIpv4(value: String?): Inet4Address? {
    val parts = value?.split('.') ?: return null
    if (parts.size != 4) return null
    val bytes = ByteArray(4)
    for ((index, part) in parts.withIndex()) {
        val octet = part.toIntOrNull() ?: return null
        if (octet !in 0..255 || octet.toString() != part) return null
        bytes[index] = octet.toByte()
    }
    return (InetAddress.getByAddress(bytes) as Inet4Address).takeIf { it.isSiteLocalAddress }
}

internal fun localLanAddresses(): List<Inet4Address> =
    lanBindings(multicast = false).map { it.address }.distinct()

internal fun lanBindings(multicast: Boolean): Set<LanBinding> {
    val interfaces = try {
        NetworkInterface.getNetworkInterfaces() ?: return emptySet()
    } catch (_: SocketException) {
        log.warning("Could not enumerate local interfaces")
        return emptySet()
    } catch (_: SecurityException) {
        log.warning("Local interface access denied")
        return emptySet()
    }
    return buildSet {
        for (network in interfaces) {
            try {
                if (!network.isUp || network.isLoopback || network.isPointToPoint) continue
                if (multicast && !network.supportsMulticast()) continue
                for (address in network.inetAddresses) {
                    if (address is Inet4Address && address.isSiteLocalAddress) add(LanBinding(network.index, address))
                }
            } catch (_: SocketException) {
                // A disappearing adapter must not suppress the remaining interfaces.
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
    }
}
