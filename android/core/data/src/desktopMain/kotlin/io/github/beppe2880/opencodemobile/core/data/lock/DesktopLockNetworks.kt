package io.github.beppe2880.opencodemobile.core.data.lock

import io.github.beppe2880.opencodemobile.core.data.server.desktopInterfaces

/**
 * The IPv4 subnets of the up, non-loopback interfaces. The Wi-Fi name is a phone concept
 * (and needs a location permission there), so it is never known on desktop.
 */
internal class DesktopLockNetworks : LockNetworks {

    override suspend fun currentName(): String? = null

    override fun subnets(): List<Subnet> = desktopInterfaces().map { (address, prefix) -> Subnet(address, prefix) }
}
