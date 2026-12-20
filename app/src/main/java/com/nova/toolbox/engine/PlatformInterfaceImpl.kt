package com.nova.toolbox.engine

import android.net.IpPrefix
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresApi
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.RoutePrefix
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import io.nekohasekai.libbox.NetworkInterface as LibboxNetworkInterface

private const val TAG = "NovaEngine"

/**
 * Default implementations for libbox's [PlatformInterface].
 *
 * Kotlin cannot inherit Java default methods, so the reference app puts the
 * defaults into a Kotlin interface and lets [NovaVpnService] implement it.
 * [NovaVpnService] overrides the handful of methods that need the actual
 * VpnService (openTun, autoDetectInterfaceControl, sendNotification...).
 */
interface PlatformInterfaceWrapper : PlatformInterface {

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    /** Overridden by NovaVpnService to call VpnService.protect(fd). */
    override fun autoDetectInterfaceControl(fd: Int) {}

    /** Overridden by NovaVpnService to build and establish the TUN interface. */
    override fun openTun(options: TunOptions): Int {
        error("android: tun inbound requires NovaVpnService")
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        try {
            val owner: ConnectionOwner = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uid = NovaNet.connectivity.getConnectionOwnerUid(
                    ipProtocol,
                    InetSocketAddress(sourceAddress, sourcePort),
                    InetSocketAddress(destinationAddress, destinationPort),
                )
                if (uid == Process.INVALID_UID) error("android: connection owner not found")
                ConnectionOwner().also { it.userId = uid }
            } else {
                Libbox.findConnectionOwner(
                    ipProtocol,
                    sourceAddress,
                    sourcePort,
                    destinationAddress,
                    destinationPort,
                )
            }
            val packages = runCatching {
                NovaNet.packageManager.getPackagesForUid(owner.userId)
            }.getOrNull()?.toList().orEmpty()
            owner.userName = packages.firstOrNull() ?: ""
            owner.setAndroidPackageNames(StringArray(packages.iterator()))
            return owner
        } catch (e: Exception) {
            Log.e(TAG, "findConnectionOwner failed", e)
            throw e
        }
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        NetworkMonitor.setListener(listener)
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        NetworkMonitor.clearListener()
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val connectivity = NovaNet.connectivity
        val networks = runCatching { connectivity.allNetworks?.toList().orEmpty() }.getOrDefault(emptyList())
        val networkInterfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        }.getOrDefault(emptyList())
        val interfaces = mutableListOf<LibboxNetworkInterface>()
        for (network in networks) {
            runCatching {
                val linkProperties = connectivity.getLinkProperties(network) ?: return@runCatching
                val networkCapabilities = connectivity.getNetworkCapabilities(network) ?: return@runCatching
                val name = linkProperties.interfaceName ?: return@runCatching
                val networkInterface = networkInterfaces.find { it.name == name } ?: return@runCatching

                val boxInterface = LibboxNetworkInterface()
                boxInterface.name = name
                boxInterface.dnsServer = StringArray(
                    linkProperties.dnsServers.mapNotNull { it.hostAddress }.iterator(),
                )
                boxInterface.gateway = StringArray(
                    linkProperties.routes
                        .filter { it.destination.prefixLength == 0 }
                        .mapNotNull { it.gateway }
                        .filterNot { it.isAnyLocalAddress }
                        .mapNotNull { it.hostAddress }
                        .iterator(),
                )
                boxInterface.type = when {
                    networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Libbox.InterfaceTypeWIFI
                    networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Libbox.InterfaceTypeCellular
                    networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Libbox.InterfaceTypeEthernet
                    else -> Libbox.InterfaceTypeOther
                }
                boxInterface.index = networkInterface.index
                runCatching { boxInterface.mtu = networkInterface.mtu }.onFailure {
                    Log.w(TAG, "failed to get mtu for interface $name", it)
                }
                boxInterface.addresses = StringArray(
                    networkInterface.interfaceAddresses.map { it.toPrefix() }.iterator(),
                )
                var dumpFlags = 0
                if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    dumpFlags = OsConstants.IFF_UP or OsConstants.IFF_RUNNING
                }
                if (networkInterface.isLoopback) {
                    dumpFlags = dumpFlags or OsConstants.IFF_LOOPBACK
                }
                if (networkInterface.isPointToPoint) {
                    dumpFlags = dumpFlags or OsConstants.IFF_POINTOPOINT
                }
                if (networkInterface.supportsMulticast()) {
                    dumpFlags = dumpFlags or OsConstants.IFF_MULTICAST
                }
                boxInterface.flags = dumpFlags
                boxInterface.metered =
                    !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                interfaces.add(boxInterface)
            }.onFailure {
                Log.w(TAG, "inspect network $network failed", it)
            }
        }
        return InterfaceArray(interfaces.iterator())
    }

    override fun underNetworkExtension(): Boolean = false

    override fun underAppStore(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun clearDNSCache() {}

    override fun readWIFIState(): WIFIState = WIFIState("", "")

    override fun localDNSTransport(): LocalDNSTransport? = LocalResolver

    override fun startNeighborMonitor(listener: NeighborUpdateListener?) {}

    override fun closeNeighborMonitor(listener: NeighborUpdateListener?) {}

    override fun usePlatformShell(): Boolean = false

    override fun checkPlatformShell() {
        throw UnsupportedOperationException("android: platform shell is not supported")
    }

    override fun openShellSession(
        user: PlatformUser?,
        command: String?,
        environ: StringIterator?,
        term: String?,
        rows: Int,
        cols: Int,
    ): ShellSession {
        throw UnsupportedOperationException("android: shell session is not supported")
    }

    override fun readSystemSSHHostKey(): String {
        throw UnsupportedOperationException("android: system ssh host key is not supported")
    }

    override fun lookupSFTPServer(): String {
        throw UnsupportedOperationException("android: sftp server is not supported")
    }

    override fun tailscaleHostname(): String = Build.MODEL ?: "Android"

    override fun usePlatformBridge(): Boolean = false

    override fun createBridge(options: BridgeOptions?): BridgeSession {
        throw UnsupportedOperationException("android: bridge is not supported")
    }

    override fun lookupUser(username: String?): PlatformUser {
        throw UnsupportedOperationException("android: lookupUser is not supported")
    }

    override fun registerMyInterface(name: String?) {}

    override fun sendNotification(notification: Notification?) {
        if (notification == null) return
        Log.i(TAG, "core notification: ${notification.title} / ${notification.body}")
    }

    override fun cancelNotification(identifier: String?, typeID: Int) {}
}

/** Adapter that exposes a Kotlin iterator as libbox's [StringIterator]. */
class StringArray(private val iterator: Iterator<String>) : StringIterator {
    override fun len(): Int = 0 // not used by core

    override fun hasNext(): Boolean = iterator.hasNext()

    override fun next(): String = iterator.next()
}

/** Adapter that exposes a Kotlin iterator as libbox's NetworkInterfaceIterator. */
class InterfaceArray(
    private val iterator: Iterator<LibboxNetworkInterface>,
) : NetworkInterfaceIterator {
    override fun hasNext(): Boolean = iterator.hasNext()

    override fun next(): LibboxNetworkInterface = iterator.next()
}

fun Iterable<String>.toStringIterator(): StringIterator = StringArray(iterator())

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun RoutePrefix.toIpPrefix(): IpPrefix = IpPrefix(InetAddress.getByName(address()), prefix())

private fun InterfaceAddress.toPrefix(): String =
    if (address is Inet6Address) {
        "${InetAddress.getByAddress(address.address).hostAddress}/$networkPrefixLength"
    } else {
        "${address.hostAddress}/$networkPrefixLength"
    }
