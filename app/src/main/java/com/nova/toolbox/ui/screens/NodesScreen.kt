package com.nova.toolbox.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.Profile
import com.nova.toolbox.data.Subscription
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.data.isUdpOnlyProtocol
import com.nova.toolbox.engine.EngineState
import com.nova.toolbox.engine.EngineStatus
import com.nova.toolbox.net.SpeedTestException
import com.nova.toolbox.net.SpeedTester
import com.nova.toolbox.net.ShareLinkParser
import com.nova.toolbox.net.SubscriptionImport
import com.nova.toolbox.net.SubscriptionFetcher
import com.nova.toolbox.ui.components.NovaCard
import com.nova.toolbox.ui.components.NodeAvatar
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.components.NovaPrimaryButton
import com.nova.toolbox.ui.components.NovaSwitch
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.TagPill
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Danger
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Latte
import com.nova.toolbox.ui.theme.Lilac
import com.nova.toolbox.ui.theme.LilacDeep
import com.nova.toolbox.ui.theme.Mist
import com.nova.toolbox.ui.theme.MistDeep
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.PeachSoft
import com.nova.toolbox.ui.theme.Rose
import com.nova.toolbox.ui.theme.RoseDeep
import com.nova.toolbox.ui.theme.Sage
import com.nova.toolbox.ui.theme.SageDeep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val NODES_TAB = 0
private const val SUBS_TAB = 1

private data class NodePastel(val background: Color, val content: Color)

@Composable
private fun nodePastels(): List<NodePastel> = listOf(
    NodePastel(Peach, CaramelDeep),
    NodePastel(Butter, CaramelDeep),
    NodePastel(Sage, SageDeep),
    NodePastel(Mist, MistDeep),
    NodePastel(Lilac, LilacDeep),
    NodePastel(Rose, RoseDeep),
)

@Composable
private fun nodePastel(key: String): NodePastel {
    val pastels = nodePastels()
    return pastels[(key.hashCode() and 0x7fffffff) % pastels.size]
}

/**
 * Nodes & subscriptions screen. Two pill sub-tabs: a searchable node list with
 * paste/QR import and per-node actions, and a subscription manager with manual
 * refresh, auto-update toggle, edit and delete.
 */
@Composable
fun NodesScreen() {
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(NODES_TAB) }
    var query by rememberSaveable { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var showAddSub by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<Profile?>(null) }
    var qrProfile by remember { mutableStateOf<Profile?>(null) }
    var deletingProfile by remember { mutableStateOf<Profile?>(null) }
    var deletingSub by remember { mutableStateOf<Subscription?>(null) }
    var editingSub by remember { mutableStateOf<Subscription?>(null) }
    var updatingIds by remember { mutableStateOf(setOf<String>()) }
    var testingIds by remember { mutableStateOf(setOf<String>()) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showScanner = true
        } else {
            showToast(context, "需要相机权限才能扫码")
        }
    }

    fun requestScan() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            showScanner = true
        } else {
            runCatching { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                .onFailure { showToast(context, "无法请求相机权限") }
        }
    }

    // Picks the first imported node when nothing valid is selected yet.
    fun activateIfNeeded(profiles: List<Profile>) {
        if (profiles.isEmpty()) return
        if (NovaGraph.repo.profile(NovaGraph.repo.data.value.settings.activeProfileId) == null) {
            NovaGraph.repo.setActiveProfile(profiles.first().id)
        }
    }

    // Real, protocol-agnostic node test (v1.4.1). Temporarily connects the VPN through the
    // chosen node, runs SpeedTester through the real tunnel (HTTP latency + download + upload),
    // stores the measured values on the profile, then restores the previous node / connection.
    var realTesting by remember { mutableStateOf(false) }

    suspend fun awaitEngine(timeoutMs: Long, predicate: (EngineState) -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate(NovaGraph.engine.state.value)) return true
            delay(120)
        }
        return predicate(NovaGraph.engine.state.value)
    }

    fun realSpeedTest(profile: Profile) {
        if (testingIds.contains(profile.id)) return
        if (realTesting) {
            showToast(context, "已有真实测速在进行中，请稍候")
            return
        }
        if (profile.server.isBlank() || profile.port !in 1..65535) {
            showToast(context, "该节点缺少有效的服务器或端口")
            return
        }
        val engine = NovaGraph.engine
        val repo = NovaGraph.repo
        val status = engine.state.value.status
        if (status == EngineStatus.STARTING || status == EngineStatus.STOPPING) {
            showToast(context, "VPN 正在启动或停止，请稍候再测速")
            return
        }
        realTesting = true
        testingIds = testingIds + profile.id
        scope.launch {
            val before = repo.data.value.settings
            val prevId = before.activeProfileId
            val wasRunning = status == EngineStatus.STARTED
            val alreadyConnectedToTarget = wasRunning && prevId == profile.id
            var switched = false
            try {
                if (!alreadyConnectedToTarget) {
                    // In-place core reload is not reliable when the protocol family changes
                    // (e.g. VLESS -> Hysteria2 can leave stale DNS state giving NXDOMAIN),
                    // so do a clean stop/start for the temporary probe.
                    if (engine.state.value.isActive) {
                        engine.stop()
                        awaitEngine(8_000L) { it.status == EngineStatus.STOPPED }
                    }
                    if (prevId != profile.id) repo.setActiveProfile(profile.id)
                    switched = true
                    engine.start()
                    val ready = awaitEngine(15_000L) { s ->
                        (s.status == EngineStatus.STARTED && s.profileName == profile.name) ||
                            (s.status == EngineStatus.STOPPED && !s.error.isNullOrBlank())
                    }
                    val now = engine.state.value
                    if (!ready || now.status != EngineStatus.STARTED) {
                        val reason = now.error?.takeIf { it.isNotBlank() } ?: "启动超时（当前状态：${now.status}）"
                        val hint = if (reason.contains("授权") || reason.contains("permission", ignoreCase = true)) "。请先在首页授予 VPN 权限" else ""
                        throw SpeedTestException("无法连接到该节点：$reason$hint")
                    }
                    delay(350L)
                }
                // Fast path: one real HTTP GET through the node's tunnel (NekoBox-style URL test).
                var ping = -1
                var lastPingError: Exception? = null
                for (attempt in 0 until 2) {
                    try {
                        ping = SpeedTester.pingOnly(repo.data.value.settings.testUrl)
                        lastPingError = null
                        break
                    } catch (e: SpeedTestException) {
                        lastPingError = e
                        if (attempt == 0) delay(300L)
                    }
                }
                if (lastPingError != null || ping < 0) throw lastPingError ?: SpeedTestException("延迟测试失败")
                val latest = repo.profile(profile.id) ?: profile
                repo.upsertProfile(latest.copy(realPingMs = ping, downloadMbps = null, uploadMbps = null))
                // Show the measured pill immediately; restoring the previous node runs in finally.
                testingIds = testingIds - profile.id
                showToast(context, "「${latest.name}」实测延迟 $ping ms（HTTP 经该节点）")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                showToast(context, "「${profile.name}」真实测速失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                try {
                    if (switched) {
                        if (engine.state.value.isActive || engine.state.value.status == EngineStatus.STARTED) {
                            engine.stop()
                            awaitEngine(8_000L) { it.status == EngineStatus.STOPPED }
                        }
                        if (prevId != null && prevId != profile.id) repo.setActiveProfile(prevId)
                        if (wasRunning) {
                            engine.start()
                            awaitEngine(15_000L) { it.status == EngineStatus.STARTED || (it.status == EngineStatus.STOPPED && !it.error.isNullOrBlank()) }
                        }
                    }
                } catch (_: Exception) {
                }
                testingIds = testingIds - profile.id
                realTesting = false
            }
        }
    }

    fun refreshSubscription(sub: Subscription) {
        if (sub.id in updatingIds) return
        updatingIds = updatingIds + sub.id
        scope.launch {
            try {
                val content = withContext(Dispatchers.IO) {
                    SubscriptionFetcher().fetch(sub.url, sub.userAgent)
                }
                val result = withContext(Dispatchers.IO) {
                    SubscriptionImport.parse(content, sub.id)
                }
                // The subscription may have been deleted while it was downloading.
                if (NovaGraph.repo.data.value.subscriptions.none { it.id == sub.id }) return@launch
                if (result.profiles.isEmpty()) {
                    val message = result.errors.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: "订阅内容里没有可用节点"
                    NovaGraph.repo.updateSubscription(sub.id) { current ->
                        current.copy(lastUpdated = System.currentTimeMillis(), lastError = message)
                    }
                    showToast(context, "「${sub.name}」更新失败：$message")
                } else {
                    NovaGraph.repo.replaceSubscriptionProfiles(sub.id, result.profiles)
                    NovaGraph.repo.updateSubscription(sub.id) { current ->
                        current.copy(
                            lastUpdated = System.currentTimeMillis(),
                            profileCount = result.profiles.size,
                            lastError = result.errors.firstOrNull() ?: "",
                        )
                    }
                    tab = SUBS_TAB
                    showToast(context, "「${sub.name}」已更新，共 ${result.profiles.size} 个节点")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val message = t.message?.takeIf { it.isNotBlank() } ?: "网络错误"
                if (NovaGraph.repo.data.value.subscriptions.any { it.id == sub.id }) {
                    NovaGraph.repo.updateSubscription(sub.id) { current ->
                        current.copy(lastError = message)
                    }
                }
                showToast(context, "「${sub.name}」更新失败：$message")
            } finally {
                updatingIds = updatingIds - sub.id
            }
        }
    }


    fun addSubscriptionFromUrl(url: String) {
        val trimmed = url.trim()
        if (!SubscriptionImport.looksLikeSubscriptionUrl(trimmed)) {
            showToast(context, "这不是有效的订阅链接")
            return
        }
        val existing = NovaGraph.repo.data.value.subscriptions.firstOrNull { it.url.trim() == trimmed }
        if (existing != null) {
            showImport = false
            tab = SUBS_TAB
            showToast(context, "订阅已存在，正在更新「${existing.name}」")
            refreshSubscription(existing)
            return
        }
        val sub = Subscription(
            name = SubscriptionImport.subscriptionNameFromUrl(trimmed),
            url = trimmed,
            autoUpdate = true,
        )
        NovaGraph.repo.addSubscription(sub)
        showImport = false
        tab = SUBS_TAB
        showToast(context, "正在拉取订阅「${sub.name}」…")
        refreshSubscription(sub)
    }

    fun importScannedText(raw: String) {
        showScanner = false
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        if (SubscriptionImport.looksLikeSubscriptionUrl(trimmed)) {
            addSubscriptionFromUrl(trimmed)
            return
        }
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { ShareLinkParser.parse(trimmed) }
            }
            outcome.onSuccess { result ->
                if (result.profiles.isEmpty()) {
                    showToast(context, result.errors.firstOrNull() ?: "二维码里没有可识别的节点链接")
                } else {
                    NovaGraph.repo.addProfiles(result.profiles)
                    activateIfNeeded(result.profiles)
                    tab = NODES_TAB
                    showToast(context, "已导入 ${result.profiles.size} 个节点")
                }
            }.onFailure { t ->
                showToast(context, "解析失败：${t.message ?: "未知错误"}")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Text(
                    text = "节点",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Espresso,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "导入、切换和管理你的节点与订阅",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Mocha,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = "节点 ${data.profiles.size}",
                    icon = Icons.Rounded.Public,
                    selected = tab == NODES_TAB,
                    onClick = { tab = NODES_TAB },
                )
                PillButton(
                    text = "订阅 ${data.subscriptions.size}",
                    icon = Icons.Rounded.Link,
                    selected = tab == SUBS_TAB,
                    onClick = { tab = SUBS_TAB },
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (tab == NODES_TAB) {
                NodesTab(
                    profiles = data.profiles,
                    activeId = data.settings.activeProfileId,
                    query = query,
                    onQueryChange = { query = it },
                    onImport = { showImport = true },
                    onScan = { requestScan() },
                    onSelect = { profile ->
                        if (data.settings.activeProfileId == profile.id) {
                            showToast(context, "当前已是「${profile.name}」")
                        } else {
                            NovaGraph.repo.setActiveProfile(profile.id)
                            showToast(context, "已切换到「${profile.name}」")
                        }
                    },
                    onEdit = { editingProfile = it },
                    onQr = { profile ->
                        if (profile.shareLink.isNotBlank()) {
                            qrProfile = profile
                        } else {
                            showToast(context, "该节点没有原始分享链接")
                        }
                    },
                    onCopy = { profile -> copyShareLink(context, profile) },
                    onDelete = { deletingProfile = it },
                    testingIds = testingIds,
                    onTestLatency = { realSpeedTest(it) },
                )
            } else {
                SubscriptionsTab(
                    subscriptions = data.subscriptions,
                    profiles = data.profiles,
                    updatingIds = updatingIds,
                    onAdd = { showAddSub = true },
                    onRefresh = { refreshSubscription(it) },
                    onEdit = { editingSub = it },
                    onDelete = { deletingSub = it },
                    onToggleAutoUpdate = { sub, checked ->
                        NovaGraph.repo.updateSubscription(sub.id) { it.copy(autoUpdate = checked) }
                    },
                )
            }
        }
    }

    // ------------------------------------------------------------------ dialogs

    if (showImport) {
        ImportDialog(
            onDismiss = { showImport = false },
            onSubscriptionUrl = { url -> addSubscriptionFromUrl(url) },
            onImported = { profiles, errors ->
                NovaGraph.repo.addProfiles(profiles)
                activateIfNeeded(profiles)
                showImport = false
                tab = NODES_TAB
                showToast(context, "已导入 ${profiles.size} 个节点")
                if (errors.isNotEmpty()) {
                    showToast(context, "有 ${errors.size} 条链接无法解析：${errors.first().take(40)}")
                }
            },
        )
    }

    if (showScanner) {
        QrScannerDialog(
            onDismiss = { showScanner = false },
            onDecoded = { code -> importScannedText(code) },
        )
    }

    editingProfile?.let { target ->
        EditProfileDialog(
            profile = target,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                NovaGraph.repo.upsertProfile(updated)
                editingProfile = null
                showToast(context, "已保存「${updated.name}」")
            },
        )
    }

    qrProfile?.let { target ->
        QrCodeDialog(
            title = target.name,
            content = target.shareLink,
            onDismiss = { qrProfile = null },
        )
    }

    deletingProfile?.let { target ->
        val active = data.settings.activeProfileId == target.id
        NovaDialog(
            title = "删除节点",
            onDismiss = { deletingProfile = null },
            confirmText = "删除",
            onConfirm = {
                val wasActive = NovaGraph.repo.data.value.settings.activeProfileId == target.id
                NovaGraph.repo.deleteProfile(target.id)
                deletingProfile = null
                val next = NovaGraph.repo.profile(NovaGraph.repo.data.value.settings.activeProfileId)
                val message = when {
                    wasActive && next != null -> "已删除「${target.name}」，已切换到「${next.name}」"
                    wasActive -> "已删除「${target.name}」，当前没有可用节点"
                    else -> "已删除「${target.name}」"
                }
                showToast(context, message)
            },
        ) {
            Text(
                text = "确定要删除节点「${target.name}」吗？此操作无法撤销。",
                style = MaterialTheme.typography.bodyMedium,
                color = Mocha,
            )
            if (active) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PeachSoft)
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = CaramelDeep,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "这是当前正在使用的节点，删除后会自动切换到其他节点。",
                        style = MaterialTheme.typography.bodySmall,
                        color = CaramelDeep,
                    )
                }
            }
        }
    }

    deletingSub?.let { target ->
        val related = data.profiles.filter { it.subscriptionId == target.id }
        val activeInside = related.any { it.id == data.settings.activeProfileId }
        NovaDialog(
            title = "删除订阅",
            onDismiss = { deletingSub = null },
            confirmText = "删除",
            onConfirm = {
                NovaGraph.repo.deleteSubscription(target.id)
                deletingSub = null
                showToast(context, "已删除订阅「${target.name}」")
            },
        ) {
            Text(
                text = "删除订阅「${target.name}」会同时移除它名下的 ${related.size} 个节点，且无法恢复。",
                style = MaterialTheme.typography.bodyMedium,
                color = Mocha,
            )
            if (activeInside) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Rose)
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = RoseDeep,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "当前正在使用该订阅里的节点，删除后会自动切换到其他节点。",
                        style = MaterialTheme.typography.bodySmall,
                        color = RoseDeep,
                    )
                }
            }
        }
    }

    if (showAddSub) {
        SubscriptionDialog(
            initial = null,
            onDismiss = { showAddSub = false },
            onSave = { name, url, autoUpdate ->
                val sub = Subscription(name = name, url = url, autoUpdate = autoUpdate)
                NovaGraph.repo.addSubscription(sub)
                showAddSub = false
                tab = SUBS_TAB
                showToast(context, "已添加订阅「${sub.name}」，正在拉取节点…")
                refreshSubscription(sub)
            },
        )
    }

    editingSub?.let { target ->
        SubscriptionDialog(
            initial = target,
            onDismiss = { editingSub = null },
            onSave = { name, url, autoUpdate ->
                NovaGraph.repo.updateSubscription(target.id) {
                    it.copy(name = name, url = url, autoUpdate = autoUpdate)
                }
                editingSub = null
                showToast(context, "已保存订阅「$name」")
            },
        )
    }
}

// ----------------------------------------------------------------------- nodes tab

@Composable
private fun NodesTab(
    profiles: List<Profile>,
    activeId: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onImport: () -> Unit,
    onScan: () -> Unit,
    onSelect: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onQr: (Profile) -> Unit,
    onCopy: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    testingIds: Set<String>,
    onTestLatency: (Profile) -> Unit,
) {
    val filtered = remember(profiles, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            profiles
        } else {
            profiles.filter { profile ->
                profile.name.contains(q, ignoreCase = true) ||
                    profile.server.contains(q, ignoreCase = true) ||
                    profile.type.contains(q, ignoreCase = true) ||
                    protocolLabel(profile.type).contains(q, ignoreCase = true) ||
                    profile.group.contains(q, ignoreCase = true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            SearchPill(query = query, onQueryChange = onQueryChange)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (query.isBlank()) "共 ${profiles.size} 个节点" else "找到 ${filtered.size} 个节点",
                    style = MaterialTheme.typography.titleSmall,
                    color = Mocha,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(CreamSurface)
                        .border(1.dp, OutlineSoft, CircleShape)
                        .clickable(onClick = onScan),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = "扫码导入",
                        tint = Espresso,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                PillButton(
                    text = "导入",
                    icon = Icons.Rounded.Add,
                    selected = true,
                    onClick = onImport,
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                profiles.isEmpty() -> EmptyNodes(onImport = onImport, onScan = onScan)
                filtered.isEmpty() -> SearchEmpty(query = query.trim(), onClear = { onQueryChange("") })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = filtered, key = { it.id }) { profile ->
                        ProfileCard(
                            profile = profile,
                            active = profile.id == activeId,
                            onSelect = { onSelect(profile) },
                            onEdit = { onEdit(profile) },
                            onQr = { onQr(profile) },
                            onCopy = { onCopy(profile) },
                            onDelete = { onDelete(profile) },
                            testing = profile.id in testingIds,
                            onTestLatency = { onTestLatency(profile) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPill(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        placeholder = {
            Text(
                text = "搜索名称、协议或服务器",
                style = MaterialTheme.typography.bodyMedium,
                color = Latte,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = Mocha,
                modifier = Modifier.size(19.dp),
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = Mocha,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        shape = RoundedCornerShape(50),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = CreamSurface,
            unfocusedContainerColor = CreamSurface,
            focusedBorderColor = Caramel,
            unfocusedBorderColor = OutlineSoft,
            cursorColor = Caramel,
            focusedTextColor = Espresso,
            unfocusedTextColor = Espresso,
        ),
    )
}

@Composable
private fun EmptyNodes(onImport: () -> Unit, onScan: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(PeachSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = CaramelDeep,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "还没有节点",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Espresso,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "粘贴 ss / vmess / vless / trojan 等分享链接，或扫一扫二维码，几秒就能导入。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Mocha,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                NovaPrimaryButton(
                    text = "粘贴链接导入",
                    icon = Icons.Rounded.Add,
                    onClick = onImport,
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = "扫码导入",
                    icon = Icons.Rounded.QrCodeScanner,
                    onClick = onScan,
                    containerColor = CreamSurface,
                )
            }
        }
    }
}

@Composable
private fun SearchEmpty(query: String, onClear: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Butter),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = CaramelDeep,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "没有找到匹配的节点",
            style = MaterialTheme.typography.titleMedium,
            color = Espresso,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "没有名称、协议或服务器包含「$query」的节点",
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        PillButton(
            text = "清空搜索",
            onClick = onClear,
            containerColor = CreamSurface,
        )
    }
}

@Composable
private fun LatencyPill(latencyMs: Int) {
    val background: Color
    val content: Color
    when {
        latencyMs <= 0 -> {
            background = CreamMuted
            content = Mocha
        }
        latencyMs <= 100 -> {
            background = Sage
            content = SageDeep
        }
        latencyMs <= 250 -> {
            background = Butter
            content = CaramelDeep
        }
        else -> {
            background = Rose
            content = RoseDeep
        }
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = when {
                latencyMs == -2 -> "需连接测速"
                latencyMs <= 0 -> "TCP 不可达"
                else -> "$latencyMs ms"
            },
            style = MaterialTheme.typography.labelSmall,
            color = content,
        )
    }
}

/** Pill showing a real measured result (HTTP latency through the tunnel + download speed). */
@Composable
private fun RealSpeedPill(profile: Profile) {
    val ping = profile.realPingMs ?: return
    val background: Color
    val content: Color
    when {
        ping <= 300 -> {
            background = Sage
            content = SageDeep
        }
        ping <= 800 -> {
            background = Butter
            content = CaramelDeep
        }
        else -> {
            background = Rose
            content = RoseDeep
        }
    }
    val label = buildString {
        profile.downloadMbps?.let { speed ->
            append("↓")
            append(String.format(Locale.US, "%.1f", speed))
            append("M · ")
        }
        append("${ping}ms")
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = content)
    }
}

@Composable
private fun ProfileCard(
    profile: Profile,
    active: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onQr: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    testing: Boolean = false,
    onTestLatency: () -> Unit = {},
) {
    var menuOpen by remember(profile.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    val palette = nodePastel(profile.name + profile.type)
    val initial = profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "N"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CreamSurface)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) Caramel else OutlineSoft,
                shape = shape,
            )
            .clickable(onClick = onSelect)
            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NodeAvatar(
            name = profile.name,
            seed = profile.name + profile.type,
            size = 46.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Peach)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = CaramelDeep,
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "当前",
                            style = MaterialTheme.typography.labelSmall,
                            color = CaramelDeep,
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TagPill(
                    text = protocolLabel(profile.type),
                    container = palette.background,
                    content = palette.content,
                )
                TagPill(
                    text = profile.group.ifBlank { "默认" },
                    container = CreamMuted,
                    content = Mocha,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (profile.server.isBlank()) "未填写服务器" else "${profile.server}:${profile.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (testing) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = Caramel,
                        strokeWidth = 2.dp,
                    )
                } else if (profile.realPingMs != null) {
                    Spacer(Modifier.width(6.dp))
                    RealSpeedPill(profile)
                } else if (!isUdpOnlyProtocol(profile.type) && profile.latencyMs != null && profile.latencyMs > 0) {
                    // Legacy TCP-handshake estimate (only positive results are still shown).
                    Spacer(Modifier.width(6.dp))
                    LatencyPill(latencyMs = profile.latencyMs)
                }
            }
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作",
                    tint = Mocha,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            "真实延迟测试（快速，临时连接）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Espresso,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = Mocha,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onTestLatency()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text("编辑", style = MaterialTheme.typography.bodyMedium, color = Espresso)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = Mocha,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text("分享二维码", style = MaterialTheme.typography.bodyMedium, color = Espresso)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = Mocha,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onQr()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "复制链接",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (profile.shareLink.isBlank()) Latte else Espresso,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = if (profile.shareLink.isBlank()) Latte else Mocha,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = profile.shareLink.isNotBlank(),
                    onClick = {
                        menuOpen = false
                        onCopy()
                    },
                )
                HorizontalDivider(color = OutlineSoft)
                DropdownMenuItem(
                    text = {
                        Text("删除", style = MaterialTheme.typography.bodyMedium, color = Danger)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = Danger,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

// --------------------------------------------------------------- subscriptions tab

@Composable
private fun SubscriptionsTab(
    subscriptions: List<Subscription>,
    profiles: List<Profile>,
    updatingIds: Set<String>,
    onAdd: () -> Unit,
    onRefresh: (Subscription) -> Unit,
    onEdit: (Subscription) -> Unit,
    onDelete: (Subscription) -> Unit,
    onToggleAutoUpdate: (Subscription, Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "共 ${subscriptions.size} 个订阅",
                style = MaterialTheme.typography.titleSmall,
                color = Mocha,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = "添加订阅",
                icon = Icons.Rounded.Add,
                selected = true,
                onClick = onAdd,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (subscriptions.isEmpty()) {
                EmptySubscriptions(onAdd = onAdd)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = subscriptions, key = { it.id }) { subscription ->
                        SubscriptionCard(
                            subscription = subscription,
                            profileCount = profiles.count { it.subscriptionId == subscription.id },
                            updating = subscription.id in updatingIds,
                            onRefresh = { onRefresh(subscription) },
                            onEdit = { onEdit(subscription) },
                            onDelete = { onDelete(subscription) },
                            onToggleAutoUpdate = { checked -> onToggleAutoUpdate(subscription, checked) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySubscriptions(onAdd: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(Mist),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MistDeep,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "还没有订阅",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Espresso,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "添加机场或自建订阅链接，拉取成功后节点会自动同步到这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Mocha,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                NovaPrimaryButton(
                    text = "添加订阅",
                    icon = Icons.Rounded.Add,
                    onClick = onAdd,
                )
            }
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: Subscription,
    profileCount: Int,
    updating: Boolean,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
) {
    NovaCard(
        color = CreamSurface,
        corner = 26.dp,
        padding = 16.dp,
        border = true,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Mist),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = MistDeep,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subscription.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subscription.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (updating) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Caramel,
                    strokeWidth = 2.dp,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TagPill(
                text = "$profileCount 个节点",
                container = PeachSoft,
                content = CaramelDeep,
            )
            if (subscription.autoUpdate) {
                TagPill(
                    text = "自动更新",
                    container = Sage,
                    content = SageDeep,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = if (subscription.lastUpdated > 0L) "更新于 ${formatUpdatedAt(subscription.lastUpdated)}" else "尚未更新",
                style = MaterialTheme.typography.labelSmall,
                color = Mocha,
                maxLines = 1,
            )
        }

        val error = subscription.lastError
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Rose)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = RoseDeep,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseDeep,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            AutoUpdateLabel()
            Spacer(Modifier.width(6.dp))
            NovaSwitch(
                checked = subscription.autoUpdate,
                onCheckedChange = onToggleAutoUpdate,
            )
            Spacer(Modifier.weight(1f))
            PillButton(
                text = "编辑",
                icon = Icons.Rounded.Edit,
                onClick = onEdit,
                containerColor = CreamMuted,
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton(
                text = if (updating) "更新中…" else "更新",
                icon = Icons.Rounded.Refresh,
                enabled = !updating,
                onClick = onRefresh,
                containerColor = CreamMuted,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = "删除",
                icon = Icons.Rounded.Delete,
                selected = true,
                selectedColor = Rose,
                selectedContent = RoseDeep,
                onClick = onDelete,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AutoUpdateLabel() {
    Text(
        text = "自动更新",
        style = MaterialTheme.typography.labelMedium,
        color = Mocha,
    )
}

// ------------------------------------------------------------------------- dialogs

@Composable
private fun ImportDialog(
    onDismiss: () -> Unit,
    onSubscriptionUrl: (String) -> Unit,
    onImported: (profiles: List<Profile>, errors: List<String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val pickQrFromGallery = rememberQrGalleryPicker(
        onDecoded = { code ->
            text = code.trim()
            error = null
            showToast(context, "已从相册识别二维码")
        },
        onError = { message -> error = message },
    )

    fun pasteFromClipboard() {
        val pasted = runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
        if (pasted.isBlank()) {
            showToast(context, "剪贴板里没有可粘贴的内容")
        } else {
            text = if (text.isBlank()) pasted.trim() else text.trimEnd() + "\n" + pasted.trim()
            error = null
        }
    }

    NovaDialog(
        title = "导入节点",
        onDismiss = onDismiss,
        confirmText = if (importing) "导入中…" else "导入",
        confirmEnabled = text.isNotBlank() && !importing,
        onConfirm = {
            if (!importing && text.isNotBlank()) {
                val raw = text.trim()
                if (SubscriptionImport.looksLikeSubscriptionUrl(raw)) {
                    onSubscriptionUrl(raw)
                } else {
                    importing = true
                    error = null
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            runCatching { ShareLinkParser.parse(raw) }
                        }
                        importing = false
                        outcome.onSuccess { result ->
                            if (result.profiles.isEmpty()) {
                                error = result.errors.firstOrNull()?.takeIf { it.isNotBlank() }
                                    ?: "没有识别到有效的节点链接，请检查后重试"
                            } else {
                                onImported(result.profiles, result.errors)
                            }
                        }.onFailure { t ->
                            error = "解析失败：${t.message ?: "未知错误"}"
                        }
                    }
                }
            }
        },
    ) {
        Text(
            text = "粘贴分享链接（每行一条）；也可以直接粘贴订阅链接，会自动加入「订阅」并拉取节点；或从相册识别二维码。",
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
            lineHeight = 18.sp,
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                if (error != null) error = null
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 150.dp, max = 220.dp),
            placeholder = {
                Text(
                    text = "ss://...\nvmess://...\nvless://...",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                color = Espresso,
                lineHeight = 18.sp,
            ),
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CreamSurface,
                unfocusedContainerColor = CreamSurface,
                focusedBorderColor = Caramel,
                unfocusedBorderColor = OutlineSoft,
                cursorColor = Caramel,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillButton(
                text = "从剪贴板粘贴",
                icon = Icons.Rounded.ContentPaste,
                onClick = { pasteFromClipboard() },
                containerColor = CreamMuted,
            )
            PillButton(
                text = "相册识码",
                onClick = { pickQrFromGallery() },
                containerColor = CreamMuted,
            )
        }
        if (text.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton(
                    text = "清空",
                    onClick = {
                        text = ""
                        error = null
                    },
                    containerColor = CreamMuted,
                )
            }
        }
        if (error != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Rose)
                    .padding(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = RoseDeep,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseDeep,
                )
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    profile: Profile,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit,
) {
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var group by remember(profile.id) { mutableStateOf(profile.group) }
    var json by remember(profile.id) { mutableStateOf(profile.outboundJson) }
    var error by remember(profile.id) { mutableStateOf<String?>(null) }

    NovaDialog(
        title = "编辑节点",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = name.isNotBlank() && json.isNotBlank(),
        onConfirm = {
            val trimmedName = name.trim()
            val trimmedJson = json.trim()
            when {
                trimmedName.isEmpty() -> error = "节点名称不能为空"
                trimmedJson.isEmpty() -> error = "出站配置不能为空"
                else -> {
                    val parsed = runCatching { Json.parseToJsonElement(trimmedJson) }.getOrNull()
                    if (parsed == null) {
                        error = "出站配置不是合法的 JSON，请检查括号和引号"
                    } else {
                        onSave(
                            profile.copy(
                                name = trimmedName,
                                group = group.trim().ifBlank { "默认" },
                                outboundJson = trimmedJson,
                            ),
                        )
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CreamMuted)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = Mocha,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${protocolLabel(profile.type)} • ${profile.server}:${profile.port}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Espresso,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "服务器与端口来自导入时解析的结果",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mocha,
                    )
                }
            }
            NovaTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (error != null) error = null
                },
                label = "名称",
            )
            NovaTextField(
                value = group,
                onValueChange = {
                    group = it
                    if (error != null) error = null
                },
                label = "分组",
                placeholder = "默认",
            )
            Column {
                Text(
                    text = "出站配置（JSON）",
                    style = MaterialTheme.typography.labelMedium,
                    color = Mocha,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                OutlinedTextField(
                    value = json,
                    onValueChange = {
                        json = it
                        if (error != null) error = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = Espresso,
                        lineHeight = 17.sp,
                    ),
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CreamSurface,
                        unfocusedContainerColor = CreamSurface,
                        focusedBorderColor = Caramel,
                        unfocusedBorderColor = OutlineSoft,
                        cursorColor = Caramel,
                    ),
                )
            }
            if (error != null) {
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger,
                )
            }
        }
    }
}

@Composable
private fun SubscriptionDialog(
    initial: Subscription?,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, autoUpdate: Boolean) -> Unit,
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var url by remember(initial?.id) { mutableStateOf(initial?.url ?: "") }
    var autoUpdate by remember(initial?.id) { mutableStateOf(initial?.autoUpdate ?: true) }
    var error by remember(initial?.id) { mutableStateOf<String?>(null) }

    NovaDialog(
        title = if (initial == null) "添加订阅" else "编辑订阅",
        onDismiss = onDismiss,
        confirmText = if (initial == null) "添加并拉取" else "保存",
        confirmEnabled = name.isNotBlank() && url.isNotBlank(),
        onConfirm = {
            val trimmedName = name.trim()
            val trimmedUrl = url.trim()
            when {
                trimmedName.isEmpty() -> error = "请给订阅起个名字"
                trimmedUrl.isEmpty() -> error = "请填写订阅链接"
                !trimmedUrl.startsWith("http://", ignoreCase = true) &&
                    !trimmedUrl.startsWith("https://", ignoreCase = true) ->
                    error = "订阅链接需要以 http:// 或 https:// 开头"
                else -> onSave(trimmedName, trimmedUrl, autoUpdate)
            }
        },
    ) {
        NovaTextField(
            value = name,
            onValueChange = {
                name = it
                if (error != null) error = null
            },
            label = "名称",
            placeholder = "例如：我的机场",
        )
        NovaTextField(
            value = url,
            onValueChange = {
                url = it
                if (error != null) error = null
            },
            label = "订阅链接",
            placeholder = "https://example.com/subscribe?...",
            keyboardType = KeyboardType.Uri,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "自动更新",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Espresso,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "在订阅卡片上标记为自动更新",
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                )
            }
            Spacer(Modifier.width(8.dp))
            NovaSwitch(
                checked = autoUpdate,
                onCheckedChange = { autoUpdate = it },
            )
        }
        if (error != null) {
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Danger,
            )
        }
    }
}

// ------------------------------------------------------------------------- helpers

private fun showToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun formatUpdatedAt(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun copyShareLink(context: Context, profile: Profile) {
    val link = profile.shareLink
    if (link.isBlank()) {
        showToast(context, "该节点没有原始分享链接")
        return
    }
    val copied = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("Nova 节点链接", link))
    }.isSuccess
    showToast(context, if (copied) "已复制「${profile.name}」的分享链接" else "复制失败")
}
