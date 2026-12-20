package com.nova.toolbox.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.nova.toolbox.NovaGraph

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
        val data = runCatching { NovaGraph.repo.data.value }.getOrNull() ?: return
        if (!data.settings.autoConnect) {
            Log.i("NovaEngine", "BOOT_COMPLETED received; auto-connect is disabled")
            runCatching { NovaGraph.engine.appendLog("设备已启动，自动连接未开启") }
            return
        }
        if (data.profiles.none { it.id == data.settings.activeProfileId }) {
            runCatching { NovaGraph.engine.appendLog("设备已启动，自动连接已开启但没有可用节点") }
            return
        }
        Log.i("NovaEngine", "BOOT_COMPLETED received; auto-connecting VPN")
        runCatching {
            NovaGraph.engine.appendLog("设备已启动，自动连接已开启，正在启动 VPN…")
            NovaGraph.engine.start()
        }.onFailure {
            runCatching { NovaGraph.engine.appendLog("自动连接失败：${it.message ?: it.javaClass.simpleName}") }
        }
    }
}
