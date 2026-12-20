package com.nova.toolbox.ui

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nova.toolbox.NovaGraph

/**
 * Returns an action that requests VPN consent when needed and then starts Nova's
 * VPN service. The system consent dialog is only shown when not already granted.
 */
@Composable
fun rememberNovaConnectAction(onDenied: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (VpnService.prepare(context) == null || result.resultCode == Activity.RESULT_OK) {
            NovaGraph.engine.start()
        } else {
            onDenied()
        }
    }
    return remember(context) {
        {
            val intent = VpnService.prepare(context)
            if (intent != null) {
                runCatching { launcher.launch(intent) }.onFailure { onDenied() }
            } else {
                NovaGraph.engine.start()
            }
        }
    }
}
