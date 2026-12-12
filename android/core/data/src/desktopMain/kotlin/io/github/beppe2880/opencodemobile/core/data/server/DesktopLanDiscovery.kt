package io.github.beppe2880.opencodemobile.core.data.server

import io.github.beppe2880.opencodemobile.core.domain.ServerDiscovery
import io.github.beppe2880.opencodemobile.core.network.LanScanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.net.Inet4Address
import java.net.NetworkInterface

/** Every up, non-loopback IPv4 interface address (network order) with its prefix length. */
internal fun desktopInterfaces(): List<Pair<ByteArray, Int>> =
    runCatching {
        NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .filter { it.address is Inet4Address }
            .map { it.address.address to it.networkPrefixLength.toInt() }
    }.getOrDefault(emptyList())

/**
 * Scans the default OpenCode port on the machine's subnets, plus loopback: on the same
 * computer the server is usually at `127.0.0.1:4096` (`opencode serve`).
 */
internal class DesktopLanDiscovery(
    private val scanner: LanScanner = LanScanner(),
) : ServerDiscovery, LocalNetworks {

    override fun discover(): Flow<String> = flow {
        val hosts = desktopInterfaces().flatMap { (address, prefix) -> LanScanner.subnetHosts(address, prefix) } + "127.0.0.1"
        emitAll(scanner.scan(hosts.distinct()))
    }

    override fun subnets(): List<LocalSubnet> = desktopInterfaces().map { (address, prefix) -> LocalSubnet.of(address, prefix) }.distinct()
}
