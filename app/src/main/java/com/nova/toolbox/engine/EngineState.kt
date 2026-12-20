package com.nova.toolbox.engine

enum class EngineStatus {
    STOPPED,
    STARTING,
    STARTED,
    STOPPING,
}

/**
 * Observable state of the sing-box VPN engine. The service writes it, the UI,
 * AI tools and the home dashboard read it.
 */
data class EngineState(
    val status: EngineStatus = EngineStatus.STOPPED,
    val profileName: String = "",
    val error: String? = null,
    val uplink: Long = 0L,
    val downlink: Long = 0L,
    val uplinkTotal: Long = 0L,
    val downlinkTotal: Long = 0L,
    val connectionsIn: Int = 0,
    val connectionsOut: Int = 0,
    val startedAt: Long = 0L,
    val logs: List<String> = emptyList(),
) {
    val isRunning: Boolean get() = status == EngineStatus.STARTED
    val isActive: Boolean get() = status == EngineStatus.STARTED || status == EngineStatus.STARTING
    val isStopping: Boolean get() = status == EngineStatus.STOPPING
}
