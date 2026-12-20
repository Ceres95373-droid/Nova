package com.nova.toolbox

import com.nova.toolbox.ai.NovaAiManager
import com.nova.toolbox.ai.NovaToolExecutor
import com.nova.toolbox.data.NovaRepository
import com.nova.toolbox.engine.EngineController

/**
 * Tiny manual dependency graph. Everything lives in the same process, so the
 * VPN service, Compose UI and the AI tool layer all talk to the same instances.
 */
object NovaGraph {
    lateinit var app: NovaApplication
        private set

    val repo: NovaRepository by lazy { NovaRepository(app) }
    val engine: EngineController by lazy { EngineController(app, repo) }
    val tools: NovaToolExecutor by lazy { NovaToolExecutor(repo, engine) }
    val ai: NovaAiManager by lazy { NovaAiManager(repo, tools) }

    fun init(app: NovaApplication) {
        this.app = app
        // Force eager construction so the service and UI share the exact same flows.
        repo
        engine
    }
}
