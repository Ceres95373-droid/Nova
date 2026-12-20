package com.nova.toolbox.engine

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import com.nova.toolbox.NovaGraph
import io.nekohasekai.libbox.InterfaceUpdateListener
import java.net.NetworkInterface

/** Access to system services through the shared Nova application instance. */
internal object NovaNet {
    val appContext: Context
        get() = NovaGraph.app.applicationContext

    val connectivity: ConnectivityManager
        get() = appContext.getSystemService(ConnectivityManager::class.java)
            ?: error("android: ConnectivityManager unavailable")

    val packageManager: PackageManager
        get() = appContext.packageManager
}

/**
 * Tracks the system's default (underlying) network and reports its interface to
 * libbox's default interface monitor.
 *
 * `registerDefaultNetworkCallback` returns the VPN interface itself on Android
 * P+, so (like the reference sing-box app) we use `registerBestMatchingNetworkCallback`
 * on 31+, `requestNetwork` on 28-30 and `registerDefaultNetworkCallback` below that.
 */
object NetworkMonitor {
    private const val TAG = "NovaEngine"

    @Volatile
    var defaultNetwork: Network? = null
        private set

    @Volatile
    private var listener: InterfaceUpdateListener? = null

    @Volatile
    private var started = false
    private var callbackRegistered = false
    private var callbackThread: HandlerThread? = null

    private val request: NetworkRequest = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
        .build()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val previous = defaultNetwork
            defaultNetwork = network
            report()
            // Real underlying network change (Wi-Fi <-> cellular): optionally reload the core so
            // old outbound sockets bound to the previous network are reset.
            if (previous != null && previous != network &&
                NovaGraph.engine.state.value.status == EngineStatus.STARTED &&
                NovaGraph.repo.data.value.settings.resetOutboundOnNetworkChange
            ) {
                runCatching {
                    NovaGraph.engine.appendLog("底层网络变化，重置出站连接")
                    NovaGraph.engine.reload()
                }.onFailure { Log.w(TAG, "reload after network change failed", it) }
            }
        }

        override fun onLost(network: Network) {
            if (defaultNetwork == network) {
                defaultNetwork = null
                val l = listener
                if (l != null) {
                    runCatching { l.updateDefaultInterface("", -1, false, false) }
                        .onFailure { Log.w(TAG, "clear default interface failed", it) }
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (defaultNetwork == network) report()
        }
    }

    /** Registers the network callback. Must be called before the TUN interface is created. */
    fun start(context: Context) {
        if (started) return
        val cm = runCatching {
            context.applicationContext.getSystemService(ConnectivityManager::class.java)
        }.getOrNull() ?: return
        started = true
        runCatching { defaultNetwork = cm.activeNetwork }
            .onFailure { Log.w(TAG, "activeNetwork failed", it) }

        val thread = HandlerThread("NovaNetwork").apply { start() }
        callbackThread = thread
        val handler = Handler(thread.looper)
        var registered = runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    cm.registerBestMatchingNetworkCallback(request, callback, handler)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                    cm.requestNetwork(request, callback, handler)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                    cm.registerDefaultNetworkCallback(callback, handler)
                else ->
                    cm.registerDefaultNetworkCallback(callback)
            }
        }.onFailure {
            Log.w(TAG, "register network callback failed, falling back", it)
        }.isSuccess
        if (!registered) {
            registered = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    cm.registerDefaultNetworkCallback(callback, handler)
                } else {
                    cm.registerDefaultNetworkCallback(callback)
                }
            }.onFailure { Log.w(TAG, "fallback network callback failed", it) }.isSuccess
        }
        callbackRegistered = registered
    }

    fun stop() {
        if (!started) {
            listener = null
            defaultNetwork = null
            return
        }
        started = false
        val cm = runCatching { NovaNet.connectivity }.getOrNull()
        if (callbackRegistered && cm != null) {
            runCatching { cm.unregisterNetworkCallback(callback) }
                .onFailure { Log.w(TAG, "unregister network callback failed", it) }
        }
        callbackRegistered = false
        runCatching { callbackThread?.quitSafely() }
        callbackThread = null
        listener = null
        defaultNetwork = null
    }

    /** Called by libbox (startDefaultInterfaceMonitor). */
    fun setListener(l: InterfaceUpdateListener) {
        listener = l
        report()
    }

    /** Called by libbox (closeDefaultInterfaceMonitor). */
    fun clearListener() {
        listener = null
    }

    /**
     * Reads the interface name/index for [defaultNetwork] and reports it to the
     * libbox listener. Retries briefly because right after a handover the
     * interface may not be visible yet. Always invoked off the main thread.
     */
    private fun report() {
        val l = listener ?: return
        val network = defaultNetwork
        if (network == null) {
            runCatching { l.updateDefaultInterface("", -1, false, false) }
                .onFailure { Log.w(TAG, "updateDefaultInterface(empty) failed", it) }
            return
        }
        val cm = runCatching { NovaNet.connectivity }.getOrNull() ?: return
        for (attempt in 0 until 10) {
            val name = runCatching { cm.getLinkProperties(network)?.interfaceName }.getOrNull()
            if (!name.isNullOrEmpty()) {
                val index = runCatching { NetworkInterface.getByName(name)?.index ?: -1 }.getOrDefault(-1)
                if (index >= 0) {
                    runCatching { l.updateDefaultInterface(name, index, false, false) }
                        .onFailure { Log.w(TAG, "updateDefaultInterface failed", it) }
                    return
                }
            }
            try {
                Thread.sleep(100)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
        Log.w(TAG, "default interface for $network not resolvable yet")
    }
}
