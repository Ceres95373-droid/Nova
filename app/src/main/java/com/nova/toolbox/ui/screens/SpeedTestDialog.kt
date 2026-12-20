package com.nova.toolbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.engine.EngineStatus
import com.nova.toolbox.net.SpeedTestException
import com.nova.toolbox.net.SpeedTestProgress
import com.nova.toolbox.net.SpeedTestResult
import com.nova.toolbox.net.SpeedTester
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.Danger
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Mocha
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Real speed test of the currently connected node: HTTP latency + download + upload.
 * Traffic intentionally goes through the active VPN tunnel (SpeedTester uses a plain client).
 */
@Composable
fun SpeedTestDialog(onDismiss: () -> Unit) {
    val engineState by NovaGraph.engine.state.collectAsStateWithLifecycle()
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val activeProfile = data.profiles.firstOrNull { it.id == data.settings.activeProfileId }
    val connected = engineState.status == EngineStatus.STARTED

    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SpeedTestResult?>(null) }
    var progress by remember { mutableStateOf(SpeedTestProgress("idle", "准备测速")) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }

    fun start() {
        if (running || !connected) return
        running = true
        result = null
        error = null
        progress = SpeedTestProgress("ping", "正在测试延迟…")
        job = scope.launch {
            try {
                val r = SpeedTester.run(data.settings.testUrl) { p -> progress = p }
                result = r
            } catch (e: CancellationException) {
                progress = SpeedTestProgress("idle", "已停止测速")
            } catch (e: SpeedTestException) {
                error = e.message ?: "测速失败"
            } catch (e: Exception) {
                error = "测速失败：${e.message ?: e.javaClass.simpleName}"
            } finally {
                running = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { job?.cancel() }
    }
    LaunchedEffect(Unit) {
        if (connected) start()
    }

    val confirmText = when {
        running -> "停止"
        result != null -> "重新测速"
        else -> "开始测速"
    }
    NovaDialog(
        title = "连接测速",
        onDismiss = {
            job?.cancel()
            onDismiss()
        },
        confirmText = confirmText,
        confirmEnabled = connected || running || result != null,
        onConfirm = {
            if (running) {
                job?.cancel()
                running = false
                progress = SpeedTestProgress("idle", "已停止测速")
            } else {
                start()
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!connected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CreamBg)
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("VPN 尚未连接", style = MaterialTheme.typography.titleSmall, color = Espresso)
                        Text(
                            "请先回到首页点「一键连接」，连接后再来测速。未连接时不允许测速，避免把本地直连速度误当成节点速度。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CreamBg)
                        .padding(12.dp),
                ) {
                    Text(
                        text = activeProfile?.name?.ifBlank { "当前节点" } ?: "当前节点",
                        style = MaterialTheme.typography.titleSmall,
                        color = Espresso,
                        maxLines = 1,
                    )
                    val line = buildString {
                        if (activeProfile != null) append("${protocolLabel(activeProfile.type)} · ${activeProfile.server}:${activeProfile.port}")
                        if (data.settings.mode == "global") append(" · 全局模式")
                    }
                    if (line.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(line, style = MaterialTheme.typography.bodySmall, color = Mocha, maxLines = 1)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ping = result?.pingMs ?: progress.pingMs
                val down = result?.downloadMbps ?: progress.downloadMbps
                val up = result?.uploadMbps ?: progress.uploadMbps
                MetricBox("延迟", ping?.toString() ?: "—", "ms", Modifier.weight(1f))
                MetricBox("下载", down?.let { String.format(Locale.US, "%.1f", it) } ?: "—", "Mbps", Modifier.weight(1f))
                MetricBox("上传", up?.let { String.format(Locale.US, "%.1f", it) } ?: "—", "Mbps", Modifier.weight(1f))
            }

            if (running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Caramel, strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                    Text(progress.label, style = MaterialTheme.typography.bodySmall, color = Espresso)
                }
            } else if (error != null) {
                Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Danger, fontWeight = FontWeight.Medium)
                Text(
                    "测速请求真实经过当前 VPN 节点。若延迟失败，请检查节点是否可用；若只有下载/上传失败，可能是 Cloudflare 测速端点被节点或本地网络拦截，可稍后重试。",
                    style = MaterialTheme.typography.labelSmall,
                    color = Mocha,
                )
            } else if (result != null) {
                val r = result!!
                Text(
                    "延迟抖动 ±${r.jitterMs} ms · 下载 ${String.format(Locale.US, "%.2f", r.downloadBytes / 1_000_000.0)} MB · 上传 ${String.format(Locale.US, "%.1f", r.uploadBytes / 1_000_000.0)} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = Espresso,
                )
                Text(
                    "Mbps 为兆比特每秒（除以 8 约等于 MB/s）。结果取决于当前节点、本地网络和测速服务器，仅供参考。",
                    style = MaterialTheme.typography.labelSmall,
                    color = Mocha,
                )
            } else if (connected) {
                Text(progress.label, style = MaterialTheme.typography.bodySmall, color = Mocha)
            }

            Text(
                "测速方式：延迟为对「设置 → 连接测试链接」的 2 次 HTTP 往返取最小值；下载最多约 3 MB、上传约 0.4–1 MB，自动在 Cloudflare / CacheFly / Hetzner / OVH / httpbingo / httpbin / JSONPlaceholder 等公共测速源中挑选当前节点可用的那个，并记住上次成功的源。一轮约消耗 3–4 MB 流量。节点列表里每个节点的「真实测速」只做快速 HTTP 延迟测试；这里是完整下载/上传测速。",
                style = MaterialTheme.typography.labelSmall,
                color = Mocha,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(CreamMuted)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Mocha)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = Espresso, maxLines = 1)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = CaramelDeep)
    }
}
