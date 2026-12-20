package com.nova.toolbox.engine

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.NameNotFoundException
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.util.Log
import com.nova.toolbox.BuildConfig
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.AppSettings
import com.nova.toolbox.data.NovaData
import io.nekohasekai.libbox.CommandClient
import io.nekohasekai.libbox.CommandClientHandler
import io.nekohasekai.libbox.CommandClientOptions
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionEvents
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LogIterator
import io.nekohasekai.libbox.OutboundGroupItemIterator
import io.nekohasekai.libbox.OutboundGroupIterator
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.StatusMessage
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground VpnService that hosts the sing-box (libbox 1.14.9) core.
 *
 * It is also the [PlatformInterface] implementation (via [PlatformInterfaceWrapper]),
 * the [CommandServerHandler] (core -> app requests) and the [CommandClientHandler]
 * (periodic status + logs from the core).
 *
 * Threading model: every lifecycle transition (start / reload / stop) is
 * serialized on a single background "control" thread; the core's callbacks never
 * block and only post work to that thread. State is published exclusively
 * through [NovaGraph.engine].
 */
class NovaVpnService :
    VpnService(),
    PlatformInterfaceWrapper,
    CommandServerHandler,
    CommandClientHandler {

    companion object {
        private const val TAG = "NovaEngine"

        const val ACTION_START = "com.nova.toolbox.engine.action.START"
        const val ACTION_STOP = "com.nova.toolbox.engine.action.STOP"
        const val ACTION_RELOAD = "com.nova.toolbox.engine.action.RELOAD"

        /** Libbox.setup() must succeed at most once per process. */
        @Volatile
        private var libboxReady = false
        private val libboxSetupLock = Any()
    }

    // ------------------------------------------------------------------ fields

    private val controlExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "NovaVpnControl").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tunLock = Any()

    @Volatile
    private var fileDescriptor: ParcelFileDescriptor? = null

    @Volatile
    private var commandServer: CommandServer? = null

    @Volatile
    private var commandClient: CommandClient? = null

    // Lifecycle flags. Mutated only on controlExecutor; volatile for the main/Go threads.
    @Volatile
    private var started = false

    @Volatile
    private var starting = false

    @Volatile
    private var destroyed = false

    @Volatile
    private var pendingReload = false

    /** ACTION_START commands that have not been picked up by doStart() yet. */
    private val pendingStarts = AtomicInteger(0)

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    private var screenOnReceiver: BroadcastReceiver? = null

    /** True from the moment the first stop request is accepted until the next start. */
    private val stopRequested = AtomicBoolean(false)

    // ------------------------------------------------------------- main helpers

    private fun updateState(transform: (EngineState) -> EngineState) = NovaGraph.engine.updateState(transform)

    private fun appendLog(line: String) = NovaGraph.engine.appendLog(line)

    /** Partial WakeLock is held only while the VPN is started and the user enabled 「获取唤醒锁」. */
    private fun updateWakeLock() {
        val want = started && NovaGraph.repo.data.value.settings.keepCpuAwake
        val current = wakeLock
        if (want && current == null) {
            runCatching {
                val pm = getSystemService(PowerManager::class.java)
                val lock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nova:vpn")?.apply { setReferenceCounted(false) }
                lock?.acquire()
                wakeLock = lock
            }.onFailure { Log.w(TAG, "acquire wake lock failed", it) }
        } else if (!want && current != null) {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        val current = wakeLock ?: return
        wakeLock = null
        runCatching { if (current.isHeld) current.release() }.onFailure { Log.w(TAG, "release wake lock failed", it) }
    }

    private fun registerScreenOnReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_SCREEN_ON) return
                val data = NovaGraph.repo.data.value
                if (!data.settings.resetOutboundOnScreenWake) return
                if (NovaGraph.engine.state.value.status != EngineStatus.STARTED) return
                appendLog("屏幕唤醒，重置出站连接")
                runOnControl { doReload() }
            }
        }
        runCatching {
            registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_ON))
            screenOnReceiver = receiver
        }.onFailure { Log.w(TAG, "register screen receiver failed", it) }
    }

    private fun runOnControl(block: () -> Unit) {
        runCatching {
            controlExecutor.execute {
                runCatching(block).onFailure { Log.e(TAG, "control task failed", it) }
            }
        }.onFailure { Log.w(TAG, "control task rejected", it) }
    }

    private fun activeProfileName(data: NovaData): String {
        val id = data.settings.activeProfileId ?: return ""
        return data.profiles.firstOrNull { it.id == id }?.name.orEmpty()
    }

    private fun buildOverrideOptions(settings: AppSettings): OverrideOptions = OverrideOptions().apply {
        autoRedirect = false
        val packages = settings.perAppPackages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        when (settings.perAppMode) {
            "include" -> includePackage = StringArray((packages + packageName).distinct().iterator())
            "exclude" -> excludePackage = StringArray((packages - packageName).distinct().iterator())
            else -> Unit
        }
    }

    private fun friendlyError(t: Throwable, fallback: String): String {
        val raw = (t.message ?: "").trim()
        if (raw.isEmpty()) return fallback
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower.contains("missing vpn permission") -> "缺少 VPN 授权，请重新点击连接并在系统弹窗中允许"
            lower.contains("not prepared") || lower.contains("revoked") -> "VPN 授权已失效，请重新点击连接"
            else -> raw
        }
    }

    // ------------------------------------------------------------ service hooks

    override fun onCreate() {
        super.onCreate()
        // AI/control-plane sockets bypass Nova's own tunnel so connecting the VPN can never
        // cut off the assistant that is operating it.
        ControlPlaneNetwork.attach { socket -> protect(socket) }
        registerScreenOnReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null) {
            // Re-delivery without an action (e.g. service restart): only stay alive when running.
            if (!started && !starting) stopSelf()
            return START_NOT_STICKY
        }
        when (action) {
            ACTION_START -> {
                pendingStarts.incrementAndGet()
                if (!destroyed && !started && !starting) {
                    // startForegroundService() must be followed by startForeground() promptly.
                    runCatching {
                        ServiceNotification.startForeground(
                            this,
                            ServiceNotification.build(this, "Nova 正在连接", "点击返回 Nova", showStopAction = false),
                        )
                    }.onFailure { Log.w(TAG, "early startForeground failed", it) }
                }
                runOnControl { doStart() }
            }

            ACTION_STOP -> runOnControl { doStop() }

            ACTION_RELOAD -> runOnControl { doReload() }

            else -> Log.w(TAG, "unknown action: $action")
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        Log.i(TAG, "VPN revoked by system")
        if (stopRequested.compareAndSet(false, true)) {
            updateState { it.copy(status = EngineStatus.STOPPING) }
            appendLog("VPN 已被系统断开")
            runOnControl { finalizeStop() }
        }
    }

    override fun onDestroy() {
        destroyed = true
        screenOnReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        screenOnReceiver = null
        releaseWakeLock()
        ControlPlaneNetwork.detach()
        super.onDestroy()
        runCatching {
            controlExecutor.execute {
                starting = false
                cleanupCore()
                runCatching { ServiceNotification.stopForeground(this) }
                    .onFailure { Log.w(TAG, "stopForeground failed", it) }
                if (NovaGraph.engine.state.value.status != EngineStatus.STOPPED) {
                    updateState {
                        it.copy(
                            status = EngineStatus.STOPPED,
                            uplink = 0L,
                            downlink = 0L,
                            connectionsIn = 0,
                            connectionsOut = 0,
                            startedAt = 0L,
                        )
                    }
                }
            }
        }.onFailure { Log.w(TAG, "onDestroy cleanup rejected", it) }
        controlExecutor.shutdown()
    }

    // ------------------------------------------------------------- start / stop

    /** Runs on the control thread. */
    private fun doStart() {
        pendingStarts.decrementAndGet()
        if (destroyed || started || starting) return
        stopRequested.set(false)
        starting = true
        pendingReload = false

        val current = NovaGraph.repo.data.value
        val currentName = activeProfileName(current)
        updateState {
            it.copy(
                status = EngineStatus.STARTING,
                error = null,
                profileName = currentName,
                startedAt = System.currentTimeMillis(),
                uplink = 0L,
                downlink = 0L,
                connectionsIn = 0,
                connectionsOut = 0,
            )
        }
        showNotification(
            "Nova 正在连接",
            if (currentName.isNotBlank()) "$currentName · 正在启动…" else "点击返回 Nova",
            showStopAction = true,
        )
        appendLog("正在启动 VPN…")

        try {
            ensureLibboxSetup()

            val data = NovaGraph.repo.data.value
            val config = ConfigBuilder.build(data)
            val profileName = activeProfileName(data)

            // Start tracking the underlying network before the TUN interface is created.
            NetworkMonitor.start(applicationContext)

            val server = CommandServer(this, this)
            server.start()
            commandServer = server
            server.startOrReloadService(config, buildOverrideOptions(data.settings))

            if (stopRequested.get()) {
                // A stop arrived while the core was starting; the queued stop task cleans up.
                starting = false
                return
            }
            if (server.needWIFIState()) {
                // Our getInterfaces()/readWIFIState() work without location permission.
                appendLog("核心请求 Wi-Fi 状态（未申请定位权限，已忽略）")
            }

            started = true
            starting = false
            updateState {
                it.copy(
                    status = EngineStatus.STARTED,
                    profileName = profileName,
                    error = null,
                    startedAt = System.currentTimeMillis(),
                )
            }
            showNotification(
                "Nova 已连接",
                if (profileName.isNotBlank()) "$profileName · 点击返回 Nova" else "点击返回 Nova",
                showStopAction = true,
            )
            appendLog(if (profileName.isNotBlank()) "VPN 已启动：$profileName" else "VPN 已启动")
            updateWakeLock()

            startCommandClient()

            if (pendingReload) {
                pendingReload = false
                doReload()
            }
        } catch (t: Throwable) {
            starting = false
            val message = friendlyError(t, "启动失败")
            Log.e(TAG, "start failed", t)
            appendLog("启动失败：$message")
            cleanupCore()
            updateState {
                it.copy(
                    status = EngineStatus.STOPPED,
                    error = message,
                    uplink = 0L,
                    downlink = 0L,
                    connectionsIn = 0,
                    connectionsOut = 0,
                    startedAt = 0L,
                )
            }
            stopForegroundAndSelfIfIdle()
        }
    }

    /** Runs on the control thread. Keeps the previous session alive when the new config fails. */
    private fun doReload() {
        if (!started) {
            if (starting) {
                pendingReload = true
                appendLog("引擎正在启动，配置将在启动完成后自动应用")
            } else {
                appendLog("引擎未运行，忽略重载请求")
            }
            return
        }
        val server = commandServer
        if (server == null) {
            appendLog("引擎尚未就绪，忽略重载请求")
            return
        }
        appendLog("正在重载配置…")
        try {
            val data = NovaGraph.repo.data.value
            val config = ConfigBuilder.build(data)
            val profileName = activeProfileName(data)
            server.startOrReloadService(config, buildOverrideOptions(data.settings))
            if (server.needWIFIState()) {
                appendLog("核心请求 Wi-Fi 状态（未申请定位权限，已忽略）")
            }
            updateState { it.copy(profileName = profileName, error = null) }
            showNotification(
                "Nova 已连接",
                if (profileName.isNotBlank()) "$profileName · 点击返回 Nova" else "点击返回 Nova",
                showStopAction = true,
            )
            appendLog("配置已重载")
            updateWakeLock()
        } catch (t: Throwable) {
            val message = friendlyError(t, "重载失败")
            Log.e(TAG, "reload failed", t)
            appendLog("重载失败：$message")
            updateState { it.copy(error = message) }
        }
    }

    /** Runs on the control thread. */
    private fun doStop() {
        if (!stopRequested.compareAndSet(false, true)) return
        updateState { it.copy(status = EngineStatus.STOPPING) }
        finalizeStop()
    }

    /** Runs on the control thread. Idempotent. */
    private fun finalizeStop() {
        val wasActive = started || starting || commandServer != null || commandClient != null || fileDescriptor != null
        started = false
        starting = false
        pendingReload = false
        releaseWakeLock()
        cleanupCore()
        if (wasActive) appendLog("VPN 已停止")
        updateState {
            it.copy(
                status = EngineStatus.STOPPED,
                error = if (wasActive) null else it.error,
                profileName = "",
                uplink = 0L,
                downlink = 0L,
                connectionsIn = 0,
                connectionsOut = 0,
                startedAt = 0L,
            )
        }
        stopForegroundAndSelfIfIdle()
    }

    private fun cleanupCore() {
        started = false
        starting = false
        disconnectCommandClient()
        closeTun()
        val server = commandServer
        commandServer = null
        if (server != null) {
            runCatching { server.closeService() }.onFailure { Log.w(TAG, "closeService failed", it) }
            runCatching { server.close() }.onFailure { Log.w(TAG, "close command server failed", it) }
        }
        runCatching { NetworkMonitor.stop() }.onFailure { Log.w(TAG, "stop network monitor failed", it) }
    }

    private fun closeTun() {
        val pfd = synchronized(tunLock) {
            val current = fileDescriptor
            fileDescriptor = null
            current
        }
        if (pfd != null) {
            runCatching { pfd.close() }.onFailure { Log.w(TAG, "close tun failed", it) }
        }
    }

    private fun showNotification(title: String, text: String, showStopAction: Boolean) {
        runCatching {
            ServiceNotification.startForeground(
                this,
                ServiceNotification.build(this, title, text, showStopAction),
            )
        }.onFailure { Log.w(TAG, "startForeground failed", it) }
    }

    private fun stopForegroundAndSelfIfIdle() {
        if (pendingStarts.get() > 0) return
        mainHandler.post {
            if (destroyed || pendingStarts.get() > 0) return@post
            runCatching { ServiceNotification.stopForeground(this) }
                .onFailure { Log.w(TAG, "stopForeground failed", it) }
            stopSelf()
        }
    }

    // -------------------------------------------------------------- libbox setup

    private fun ensureLibboxSetup() {
        if (libboxReady) return
        synchronized(libboxSetupLock) {
            if (libboxReady) return
            filesDir.mkdirs()
            cacheDir.mkdirs()
            val metadata = JSONObject().apply {
                put("os", "Android " + Build.VERSION.RELEASE)
                put("sdk", Build.VERSION.SDK_INT)
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
            }.toString()
            val options = SetupOptions().apply {
                basePath = filesDir.path
                workingPath = filesDir.path
                tempPath = cacheDir.path
                fixAndroidStack = true
                commandServerListenPort = 0
                commandServerSecret = ""
                logMaxLines = 3000L
                debug = false
                crashReportSource = "Nova"
                appVersion = BuildConfig.VERSION_CODE.toString()
                appMarketingVersion = BuildConfig.VERSION_NAME
                oomKillerEnabled = false
                oomKillerDisabled = true
                powerReportEnabled = false
                platformMetadata = metadata
            }
            Libbox.setup(options)
            libboxReady = true
            Log.i(TAG, "libbox ${Libbox.version()} setup complete")
        }
    }

    // --------------------------------------------------------------- command client

    private fun startCommandClient() {
        disconnectCommandClient()
        val options = CommandClientOptions()
        options.addCommand(Libbox.CommandStatus)
        options.addCommand(Libbox.CommandLog)
        options.statusInterval = 1_000_000_000L
        try {
            val client = CommandClient(this, options)
            commandClient = client
            client.connect() // returns once connected; callbacks arrive on libbox threads
        } catch (t: Throwable) {
            // The VPN keeps working without stats; only log.
            Log.w(TAG, "command client connect failed", t)
            appendLog("状态/日志通道不可用：${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun disconnectCommandClient() {
        val client = commandClient
        commandClient = null
        if (client != null) {
            runCatching { client.disconnect() }.onFailure { Log.w(TAG, "disconnect command client failed", it) }
        }
    }

    // ----------------------------------------------------- CommandClientHandler

    override fun connected() {
        if (started) appendLog("状态通道已连接")
    }

    override fun disconnected(message: String?) {
        if (started) {
            appendLog(if (message.isNullOrBlank()) "状态通道已断开" else "状态通道已断开：$message")
        }
    }

    override fun clearLogs() {
        // The core cleared its own log buffer; keep our ring so the user can still inspect history.
    }

    override fun setDefaultLogLevel(level: Int) {}

    override fun initializeClashMode(modeList: StringIterator, currentMode: String) {}

    override fun updateClashMode(newMode: String) {}

    override fun writeGroups(message: OutboundGroupIterator?) {}

    override fun writeOutbounds(message: OutboundGroupItemIterator?) {}

    override fun writeConnectionEvents(events: ConnectionEvents?) {}

    override fun writeStatus(message: StatusMessage) {
        if (!started) return
        runCatching {
            val traffic = message.trafficAvailable
            val uplink = if (traffic) message.uplink else 0L
            val downlink = if (traffic) message.downlink else 0L
            val uplinkTotal = message.uplinkTotal
            val downlinkTotal = message.downlinkTotal
            val connectionsIn = message.connectionsIn
            val connectionsOut = message.connectionsOut
            updateState {
                it.copy(
                    uplink = uplink,
                    downlink = downlink,
                    uplinkTotal = uplinkTotal,
                    downlinkTotal = downlinkTotal,
                    connectionsIn = connectionsIn,
                    connectionsOut = connectionsOut,
                )
            }
        }.onFailure { Log.w(TAG, "writeStatus failed", it) }
    }

    override fun writeLogs(messageList: LogIterator?) {
        if (messageList == null) return
        runCatching {
            val lines = ArrayList<String>()
            while (messageList.hasNext()) {
                val entry = messageList.next()
                val text = entry.message
                if (!text.isNullOrEmpty()) lines.add(text)
            }
            if (lines.isNotEmpty()) NovaGraph.engine.appendLogs(lines)
        }.onFailure { Log.w(TAG, "writeLogs failed", it) }
    }

    // ----------------------------------------------------- CommandServerHandler

    override fun serviceStop() {
        // Called from the core (Go) thread: never block here.
        Log.i(TAG, "serviceStop requested by core")
        if (!stopRequested.compareAndSet(false, true)) return
        closeTun()
        runCatching { commandServer?.closeService() }.onFailure { Log.w(TAG, "closeService failed", it) }
        updateState { it.copy(status = EngineStatus.STOPPING) }
        appendLog("核心请求停止 VPN")
        runOnControl { finalizeStop() }
    }

    override fun serviceReload() {
        // Called from the core (Go) thread: hand the rebuild to the control thread.
        runOnControl { doReload() }
    }

    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
        available = false
        enabled = false
    }

    override fun setSystemProxyEnabled(isEnabled: Boolean) {}

    override fun connectSSHAgent(): Int = -1

    override fun triggerNativeCrash() {}

    override fun writeDebugMessage(message: String?) {
        if (!message.isNullOrBlank()) appendLog("core: $message")
    }

    // --------------------------------------------------------------- TUN interface

    /** Lets libbox protect its outbound sockets so they bypass the TUN interface. */
    override fun autoDetectInterfaceControl(fd: Int) {
        runCatching { protect(fd) }.onFailure { Log.w(TAG, "protect($fd) failed", it) }
    }

    override fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) error("android: missing vpn permission")

        val builder = Builder()
            .setSession("Nova")
            .setMtu(options.mtu)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(NovaGraph.repo.data.value.settings.metered)
        }
        if (NovaGraph.repo.data.value.settings.allowBypass) {
            builder.allowBypass()
        }

        val inet4Address = options.inet4Address
        while (inet4Address.hasNext()) {
            val address = inet4Address.next()
            builder.addAddress(address.address(), address.prefix())
        }
        val inet6Address = options.inet6Address
        while (inet6Address.hasNext()) {
            val address = inet6Address.next()
            builder.addAddress(address.address(), address.prefix())
        }

        if (options.autoRoute) {
            if (options.dnsMode.value != Libbox.DNSModeDisabled) {
                val dnsServerAddress = options.dnsServerAddress
                while (dnsServerAddress.hasNext()) {
                    builder.addDnsServer(dnsServerAddress.next())
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val inet4RouteAddress = options.inet4RouteAddress
                if (inet4RouteAddress.hasNext()) {
                    while (inet4RouteAddress.hasNext()) {
                        builder.addRoute(inet4RouteAddress.next().toIpPrefix())
                    }
                } else if (options.inet4Address.hasNext()) {
                    builder.addRoute("0.0.0.0", 0)
                }

                val inet6RouteAddress = options.inet6RouteAddress
                if (inet6RouteAddress.hasNext()) {
                    while (inet6RouteAddress.hasNext()) {
                        builder.addRoute(inet6RouteAddress.next().toIpPrefix())
                    }
                } else if (options.inet6Address.hasNext()) {
                    builder.addRoute("::", 0)
                }

                val inet4RouteExcludeAddress = options.inet4RouteExcludeAddress
                while (inet4RouteExcludeAddress.hasNext()) {
                    builder.excludeRoute(inet4RouteExcludeAddress.next().toIpPrefix())
                }
                val inet6RouteExcludeAddress = options.inet6RouteExcludeAddress
                while (inet6RouteExcludeAddress.hasNext()) {
                    builder.excludeRoute(inet6RouteExcludeAddress.next().toIpPrefix())
                }
            } else {
                val inet4RouteRange = options.inet4RouteRange
                if (inet4RouteRange.hasNext()) {
                    while (inet4RouteRange.hasNext()) {
                        val route = inet4RouteRange.next()
                        builder.addRoute(route.address(), route.prefix())
                    }
                } else if (options.inet4Address.hasNext()) {
                    builder.addRoute("0.0.0.0", 0)
                }

                val inet6RouteRange = options.inet6RouteRange
                if (inet6RouteRange.hasNext()) {
                    while (inet6RouteRange.hasNext()) {
                        val route = inet6RouteRange.next()
                        builder.addRoute(route.address(), route.prefix())
                    }
                } else if (options.inet6Address.hasNext()) {
                    builder.addRoute("::", 0)
                }
            }

            val includePackage = options.includePackage
            while (includePackage.hasNext()) {
                val pkg = includePackage.next()
                try {
                    builder.addAllowedApplication(pkg)
                } catch (e: NameNotFoundException) {
                    Log.w(TAG, "addAllowedApplication($pkg) failed", e)
                }
            }
            val excludePackage = options.excludePackage
            while (excludePackage.hasNext()) {
                val pkg = excludePackage.next()
                try {
                    builder.addDisallowedApplication(pkg)
                } catch (e: NameNotFoundException) {
                    Log.w(TAG, "addDisallowedApplication($pkg) failed", e)
                }
            }
        }

        val pfd = builder.establish() ?: error("android: the application is not prepared or is revoked")
        synchronized(tunLock) { fileDescriptor = pfd }
        return pfd.fd
    }
}
