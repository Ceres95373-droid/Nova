package com.nova.toolbox.engine

import android.util.Log
import java.net.InetAddress
import java.net.Socket

/**
 * Lets Nova's own control-plane traffic (AI provider requests, provider test) bypass the VPN
 * tunnel that Nova itself creates.
 *
 * Without this, starting the VPN reroutes OkHttp through TUN -> the current proxy node. If
 * that node is slow/unreachable (or the user's DNS setup is being repaired), the very next
 * AI request hangs until read-timeout, so the assistant appears frozen right after its own
 * start_vpn tool call. Sockets created here are passed to VpnService.protect() and, once the
 * tunnel is up, bound to the underlying (non-VPN) default network. DNS lookups use that same
 * underlying network. This object only affects explicitly prepared AI sockets; the
 * test_connection tool intentionally still uses the real VPN path.
 */
object ControlPlaneNetwork {
    private const val TAG = "NovaEngine"

    @Volatile
    private var protectSocket: ((Socket) -> Boolean)? = null

    fun attach(protector: (Socket) -> Boolean) {
        protectSocket = protector
    }

    fun detach() {
        protectSocket = null
    }

    val isVpnServiceAlive: Boolean
        get() = protectSocket != null

    /**
     * Only calls VpnService.protect() on a fresh socket. Deliberately does NOT bind the socket
     * to NetworkMonitor.defaultNetwork: on several OEM ROMs (especially 5G + VPN) binding a
     * protected socket to the underlying network black-holes traffic, which made every AI request
     * hang silently until timeout. protect() alone is sufficient to bypass Nova's TUN.
     */
    fun protectOnly(socket: Socket): Boolean {
        val protector = protectSocket ?: return false
        val protected = runCatching { protector(socket) }.getOrElse {
            Log.w(TAG, "control-plane protect failed", it)
            false
        }
        return protected
    }

    /** Legacy helper kept for callers that explicitly want protect + bind. AI no longer uses this. */
    fun prepare(socket: Socket) {
        if (!protectOnly(socket)) return
        val network = NetworkMonitor.defaultNetwork ?: return
        runCatching { network.bindSocket(socket) }.onFailure {
            // protect() alone already bypasses TUN routing; binding is an extra DNS/route guard.
            Log.w(TAG, "control-plane bindSocket failed", it)
        }
    }

    /** System DNS only. Binding to an underlying network for DNS caused the same OEM hangs. */
    fun resolveDirect(host: String): Array<InetAddress> = InetAddress.getAllByName(host)

    /** DNS lookup on the underlying network while VPN is up; system resolver otherwise. */
    fun resolve(host: String): Array<InetAddress> {
        val network = if (protectSocket != null) NetworkMonitor.defaultNetwork else null
        if (network != null) {
            val viaUnderlying = runCatching { network.getAllByName(host) }.getOrNull()
            if (!viaUnderlying.isNullOrEmpty()) return viaUnderlying
        }
        return InetAddress.getAllByName(host)
    }
}
