package com.nova.toolbox

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.nova.toolbox.net.ShareLinkParser
import com.nova.toolbox.ui.NovaRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NovaRoot()
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Mirror the 「隐藏最近任务列表」 setting onto this task. Takes effect the next time
        // the activity is resumed (e.g. after toggling the setting and returning to Nova).
        runCatching {
            val hide = NovaGraph.repo.data.value.settings.hideFromRecents
            getSystemService(ActivityManager::class.java)?.appTasks?.forEach { task -> task.setExcludeFromRecents(hide) }
        }
    }

    /** Imports share links opened from other apps (ss://, vless://, …). */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val link = intent.dataString ?: return
        val scheme = intent.data?.scheme?.lowercase() ?: return
        if (scheme !in setOf("ss", "vmess", "vless", "trojan", "hysteria2", "hy2", "tuic", "socks", "socks5")) return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ShareLinkParser.parse(link) }.getOrNull() }
            if (result != null && result.profiles.isNotEmpty()) {
                NovaGraph.repo.addProfiles(result.profiles)
                if (NovaGraph.repo.data.value.settings.activeProfileId == null) {
                    NovaGraph.repo.setActiveProfile(result.profiles.first().id)
                }
                Toast.makeText(this@MainActivity, "已导入 ${result.profiles.size} 个节点", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, result?.errors?.firstOrNull() ?: "无法识别这个分享链接", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
