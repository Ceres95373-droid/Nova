package com.nova.toolbox

import android.app.Application
import com.nova.toolbox.ui.screens.InstalledAppsCache
import com.nova.toolbox.ui.i18n.I18n

class NovaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        NovaGraph.init(this)
        I18n.init(this)
        // Pre-load installed-app metadata (no icons) so the per-app proxy screen opens instantly.
        InstalledAppsCache.warmUp(this)
    }

    companion object {
        lateinit var instance: NovaApplication
            private set
    }
}
