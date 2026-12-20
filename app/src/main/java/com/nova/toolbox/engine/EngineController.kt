package com.nova.toolbox.engine

import android.app.Application
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.nova.toolbox.data.NovaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single point of control for the sing-box engine. The controller lives in the
 * application process and is shared by the UI, the AI tools and [NovaVpnService].
 *
 * It never touches libbox directly: starting/stopping/reloading is done by
 * sending intents to [NovaVpnService], which writes every state change back
 * through [updateState] / [appendLog].
 */
class EngineController(
    private val app: Application,
    @Suppress("unused") private val repo: NovaRepository,
) {
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // While connected, edits made from the UI (mode, rules, DNS, per-app
        // routing, active node …) should take effect without a manual restart.
        // AI tool calls still run first; a debounced reload covers manual edits,
        // and transient model-request drops are retried by NovaAiManager.
        scope.launch {
            var previous: Pair<Any, Any>? = null
            var pending: Job? = null
            repo.data.collect { data ->
                // Latency/speed measurements are stored on Profile too; they must never trigger
                // a VPN reload or changing a node during a real test would restart the core.
                val key = data.settings to data.profiles.map {
                    it.copy(latencyMs = null, realPingMs = null, downloadMbps = null, uploadMbps = null)
                }
                if (previous != null && key != previous && _state.value.isRunning) {
                    pending?.cancel()
                    pending = scope.launch {
                        delay(450)
                        if (_state.value.isRunning) reload()
                    }
                }
                previous = key
            }
        }
    }

    /** Starts the VPN service. Optimistically switches to STARTING and clears the last error. */
    fun start() {
        val current = _state.value
        if (current.status == EngineStatus.STARTING || current.status == EngineStatus.STARTED) return
        val now = System.currentTimeMillis()
        _state.update {
            it.copy(
                status = EngineStatus.STARTING,
                error = null,
                startedAt = now,
                uplink = 0L,
                downlink = 0L,
                connectionsIn = 0,
                connectionsOut = 0,
            )
        }
        val intent = Intent(app, NovaVpnService::class.java).setAction(NovaVpnService.ACTION_START)
        runCatching { ContextCompat.startForegroundService(app, intent) }.onFailure { t ->
            val message = "无法启动 VPN 服务：${t.message ?: t.javaClass.simpleName}"
            Log.e(TAG, message, t)
            _state.update {
                it.copy(status = EngineStatus.STOPPED, error = message, startedAt = 0L)
            }
            appendLog("启动失败：$message")
        }
    }

    /** Asks the running service to shut down. Switches to STOPPING right away. */
    fun stop() {
        if (!_state.value.isActive) return
        _state.update { it.copy(status = EngineStatus.STOPPING) }
        val intent = Intent(app, NovaVpnService::class.java).setAction(NovaVpnService.ACTION_STOP)
        val delivered = runCatching { app.startService(intent) }.isSuccess ||
            runCatching { ContextCompat.startForegroundService(app, intent) }.isSuccess
        if (!delivered) {
            val message = "无法停止 VPN 服务"
            _state.update {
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
            appendLog("停止失败：$message")
        }
    }

    /** Rebuilds and applies the configuration if the engine is currently active. */
    fun reload() {
        if (!_state.value.isActive) return
        val intent = Intent(app, NovaVpnService::class.java).setAction(NovaVpnService.ACTION_RELOAD)
        val delivered = runCatching { app.startService(intent) }.isSuccess ||
            runCatching { ContextCompat.startForegroundService(app, intent) }.isSuccess
        if (!delivered) appendLog("无法发送重载请求，请稍后重试")
    }

    /** Used by the service to publish state transitions. Thread-safe. */
    fun updateState(transform: (EngineState) -> EngineState) {
        _state.update(transform)
    }

    /** Appends one timestamped line to the in-memory log ring (last [MAX_LOGS] lines). */
    fun appendLog(line: String) {
        val text = cleanLogLine(line)
        if (text.isEmpty()) return
        val entry = timestamp() + "  " + text
        _state.update { s -> s.copy(logs = (s.logs + entry).takeLast(MAX_LOGS)) }
        Log.d(TAG, entry)
    }

    /** Batch version of [appendLog] used for libbox log bursts. */
    fun appendLogs(lines: List<String>) {
        if (lines.isEmpty()) return
        val stamp = timestamp()
        val entries = ArrayList<String>(lines.size)
        for (line in lines) {
            val text = cleanLogLine(line)
            if (text.isNotEmpty()) entries.add(stamp + "  " + text)
        }
        if (entries.isEmpty()) return
        _state.update { s -> s.copy(logs = (s.logs + entries).takeLast(MAX_LOGS)) }
        for (entry in entries) Log.d(TAG, entry)
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    companion object {
        const val MAX_LOGS = 300
        private const val TAG = "NovaEngine"
        // libbox emits ANSI-colored log lines; strip escape sequences before
        // storing so the UI and the AI tool results stay readable.
        private val ANSI_ESCAPE = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

        private fun cleanLogLine(line: String): String = line.replace(ANSI_ESCAPE, "").trimEnd()

        private fun timestamp(): String =
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    }
}
