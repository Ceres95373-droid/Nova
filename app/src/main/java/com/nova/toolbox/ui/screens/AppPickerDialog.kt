package com.nova.toolbox.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.nova.toolbox.ui.components.NovaPrimaryButton
import com.nova.toolbox.ui.components.NovaSwitch
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Latte
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class PerAppEntry(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val uid: Int,
    val isSystem: Boolean,
    val launchable: Boolean,
)

/**
 * Process-wide installed-app catalog warmed up at application start. The dialog therefore
 * opens with the complete metadata list immediately instead of scanning packages while the
 * user waits. Icons stay lazy and are cached per package once decoded.
 */
internal object InstalledAppsCache {
    private val _apps = MutableStateFlow<List<PerAppEntry>?>(null)
    val apps: StateFlow<List<PerAppEntry>?> = _apps.asStateFlow()
    private val iconCache = ConcurrentHashMap<String, ImageBitmap>()

    @Volatile
    private var loadedAt = 0L

    @Volatile
    private var loading = false

    fun warmUp(context: Context, force: Boolean = false) {
        val fresh = _apps.value != null && System.currentTimeMillis() - loadedAt < 60_000L
        if (!force && fresh) return
        synchronized(this) {
            if (loading) return
            if (!force && _apps.value != null && System.currentTimeMillis() - loadedAt < 60_000L) return
            loading = true
        }
        val appContext = context.applicationContext
        Thread({
            try {
                val list = loadPerAppCatalog(appContext)
                if (list.isNotEmpty()) {
                    _apps.value = list
                    loadedAt = System.currentTimeMillis()
                }
            } catch (_: Throwable) {
            } finally {
                loading = false
            }
        }, "NovaAppCatalog").apply {
            isDaemon = true
            start()
        }
    }

    fun iconFor(context: Context, packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        val loaded = loadAppIcon(context.applicationContext, packageName)
        if (loaded != null) iconCache[packageName] = loaded
        return loaded
    }
}

/** Apps that almost always need a proxy in daily use (browsers, Google services, overseas social/AI). */
private val AUTO_PROXY_PREFIXES = listOf(
    "com.android.chrome", "com.chrome", "org.mozilla.firefox", "org.mozilla.fenix", "com.microsoft.emmx",
    "com.brave.browser", "com.opera.", "com.duckduckgo.mobile.android", "com.google.android.",
    "com.android.vending", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.whatsapp",
    "com.instagram.android", "com.facebook.", "com.twitter.android", "com.zhiliaoapp.musically",
    "com.ss.android.ugc.trill", "com.discord", "com.netflix.mediaclient", "com.spotify.music",
    "com.github.android", "com.openai.chatgpt", "com.anthropic.claude", "ai.perplexity.app.android",
    "ai.x.grok", "com.google.android.apps.bard", "com.reddit.frontpage", "com.linkedin.android",
    "com.snapchat.android", "com.pinterest", "tv.twitch.android.app", "com.valvesoftware.android.steam.community",
    "ch.protonmail.android", "com.protonvpn.android", "com.dropbox.android", "com.microsoft.office.outlook",
    "com.lastpass.", "com.bitwarden.", "com.notion.id", "notion.id",
)
private val AUTO_PROXY_KEYWORDS = listOf(
    "chrome", "firefox", "浏览器", "browser", "youtube", "google", "gmail", "maps", "play store",
    "telegram", "whatsapp", "instagram", "facebook", "messenger", "twitter", "tiktok", "discord",
    "netflix", "spotify", "github", "openai", "chatgpt", "claude", "gemini", "perplexity",
    "reddit", "linkedin", "snapchat", "pixiv", "pinterest", "twitch", "steam", "proton", "outlook",
    "dropbox", "onedrive", "google drive", "照片", "grok", "signal",
)

private fun needsProxy(app: PerAppEntry): Boolean {
    val pkg = app.packageName.lowercase()
    if (AUTO_PROXY_PREFIXES.any { pkg == it.trimEnd('.') || pkg.startsWith(it) }) return true
    val label = app.label.lowercase(Locale.ROOT)
    return AUTO_PROXY_KEYWORDS.any { label.contains(it) }
}

private fun modeLabel(mode: String): String = when (mode) {
    "include" -> "代理"
    "exclude" -> "绕过"
    else -> "关闭"
}

/**
 * Full-screen per-app proxy manager (v1.4): 关闭 / 代理 / 绕过 modes, app icons, search,
 * "show system apps" and a one-tap "auto-select apps that need a proxy" helper.
 *
 *  - 代理 (include): only switched-on apps go through Nova's VPN, every other app is direct.
 *  - 绕过 (exclude): switched-on apps bypass Nova's VPN, every other app goes through it.
 *  - 关闭 (off): the list is ignored; all apps follow the normal routing/VPN mode.
 * Nova itself is always excluded from the list; its AI control traffic is protected separately.
 */
@Composable
fun PerAppProxyDialog(
    initialMode: String,
    initialSelected: Set<String>,
    onDismiss: () -> Unit,
    onSave: (mode: String, packages: Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val apps by InstalledAppsCache.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(initialMode.takeIf { it in setOf("off", "include", "exclude") } ?: "off") }
    var includeSet by remember { mutableStateOf(if (initialMode == "include") initialSelected else emptySet()) }
    var excludeSet by remember { mutableStateOf(if (initialMode == "exclude") initialSelected else emptySet()) }
    var showSystem by remember { mutableStateOf(false) }
    var autoHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Usually already warmed up by NovaApplication -> list is on screen at the first frame.
        InstalledAppsCache.warmUp(context)
    }
    BackHandler(onBack = onDismiss)

    val currentSet = if (mode == "exclude") excludeSet else includeSet
    val editable = mode != "off"
    val filtered = remember(apps, query, showSystem) {
        val q = query.trim().lowercase(Locale.ROOT)
        apps.orEmpty().filter { app ->
            (showSystem || app.launchable || !app.isSystem) &&
                (q.isEmpty() || app.label.lowercase(Locale.ROOT).contains(q) || app.packageName.lowercase(Locale.ROOT).contains(q))
        }
    }
    fun toggle(pkg: String) {
        if (!editable) return
        if (mode == "exclude") excludeSet = if (pkg in excludeSet) excludeSet - pkg else excludeSet + pkg
        else includeSet = if (pkg in includeSet) includeSet - pkg else includeSet + pkg
    }
    fun autoSelect() {
        val all = apps ?: return
        val picks = all.filter { needsProxy(it) }.map { it.packageName }.toSet()
        mode = "include"
        includeSet = picks
        autoHint = if (picks.isEmpty()) {
            "没有匹配到常见需要代理的应用，请手动打开开关。"
        } else {
            "已选中 ${picks.size} 个常见需要代理的应用（浏览器、Google、海外社交与 AI 等），可继续手动增删。"
        }
    }
    val caption = when (mode) {
        "include" -> "代理模式：只有下列打开开关的应用经过 Nova VPN；其他应用直接联网（不经过 VPN）。"
        "exclude" -> "绕过模式：下列打开开关的应用绕过 Nova VPN 直接联网；其余应用都经过 Nova VPN。"
        else -> "关闭：分应用名单暂不生效，所有应用按当前路由/VPN 模式处理。选「代理」或「绕过」后再打开应用开关。"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CreamBg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭分应用代理", tint = Espresso)
                    }
                    Spacer(Modifier.width(2.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("分应用代理", style = MaterialTheme.typography.headlineMedium, color = Espresso)
                        Text("给每个应用单独开关：关闭 / 代理 / 绕过", style = MaterialTheme.typography.bodySmall, color = Mocha)
                    }
                }

                Column(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("off" to "关闭", "include" to "代理", "exclude" to "绕过").forEach { (id, label) ->
                            PillButton(
                                text = label,
                                selected = mode == id,
                                onClick = { mode = id },
                                modifier = Modifier.weight(1f),
                                containerColor = CreamMuted,
                            )
                        }
                    }
                    Text(caption, style = MaterialTheme.typography.bodySmall, color = Mocha)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("显示系统应用", style = MaterialTheme.typography.titleSmall, color = Espresso)
                            Text(
                                text = if (apps == null) "正在加载应用列表…" else "显示 ${filtered.size} 个 · 已安装 ${apps?.size ?: 0} 个（不含 Nova）",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mocha,
                            )
                        }
                        NovaSwitch(checked = showSystem, onCheckedChange = { showSystem = it })
                    }
                    PillButton(
                        text = "自动选择需要代理的应用",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = false,
                        enabled = apps != null,
                        onClick = { autoSelect() },
                        containerColor = CreamMuted,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    autoHint?.let { hint ->
                        Text(hint, style = MaterialTheme.typography.labelSmall, color = Caramel, fontWeight = FontWeight.Medium)
                    }
                    NovaTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "搜索应用名称或包名",
                        placeholder = "搜索…",
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = Mocha)
                                }
                            }
                        } else null,
                    )
                    Text(
                        text = "当前：${modeLabel(mode)} · 已选 ${currentSet.size} 个" + if (!editable) "（先选择代理或绕过模式）" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = Espresso,
                    )
                }
                Spacer(Modifier.height(6.dp))

                when {
                    apps == null -> Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(color = Caramel, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                            Text("正在读取已安装应用与图标…", style = MaterialTheme.typography.bodySmall, color = Mocha)
                        }
                    }
                    filtered.isEmpty() -> Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (query.isNotBlank()) "没有匹配「$query」的应用" else "没有可显示的应用",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Mocha,
                        )
                    }
                    else -> LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(items = filtered, key = { it.packageName }) { app ->
                            val checked = app.packageName in currentSet
                            PerAppRow(
                                app = app,
                                checked = checked,
                                enabled = editable,
                                onToggle = { toggle(app.packageName) },
                            )
                        }
                    }
                }

                Row(
                    // Extra bottom padding: some OEM gesture-navigation ROMs report dialog insets
                    // late, which previously pushed 取消/保存 half below the screen edge.
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 42.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PillButton(
                        text = "取消",
                        selected = false,
                        onClick = onDismiss,
                        containerColor = CreamMuted,
                    )
                    NovaPrimaryButton(
                        text = "保存 (${currentSet.size})",
                        enabled = apps != null,
                        onClick = {
                            val packages = when (mode) {
                                "exclude" -> excludeSet
                                "include" -> includeSet
                                else -> if (initialMode == "exclude") excludeSet else includeSet
                            }
                            onSave(mode, packages)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PerAppRow(
    app: PerAppEntry,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    var icon by remember(app.packageName) { mutableStateOf(app.icon) }
    LaunchedEffect(app.packageName) {
        if (icon == null) {
            val loaded = withContext(Dispatchers.IO) { InstalledAppsCache.iconFor(context, app.packageName) }
            if (loaded != null) icon = loaded
        }
    }
    val shape = RoundedCornerShape(20.dp)
    val rowAlpha = if (enabled) 1f else 0.62f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .clip(shape)
            .background(if (checked) CreamSurface else CreamSurface.copy(alpha = 0.72f))
            .border(1.dp, if (checked) Peach else OutlineSoft, shape)
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(
                bitmap = icon!!,
                contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Peach),
                contentAlignment = Alignment.Center,
            ) {
                Text(app.label.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Espresso)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleSmall,
                color = Espresso,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = Mocha,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "UID ${app.uid}" + if (app.isSystem) " · 系统应用" else "",
                style = MaterialTheme.typography.labelSmall,
                color = Latte,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(6.dp))
        NovaSwitch(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled)
    }
}

private fun loadPerAppCatalog(context: Context): List<PerAppEntry> {
    val pm = context.packageManager
    val ownPackage = context.packageName
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchable = runCatching { pm.queryIntentActivities(launcherIntent, 0) }
        .getOrElse { emptyList() }
        .mapNotNull { it.activityInfo?.applicationInfo?.packageName }
        .toSet()
    @Suppress("DEPRECATION")
    val installed = runCatching { pm.getInstalledApplications(0) }.getOrElse { emptyList() }
    val entries = ArrayList<PerAppEntry>()
    for (appInfo in installed) {
        val pkg = appInfo.packageName ?: continue
        if (pkg == ownPackage) continue
        val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        val isSystem = (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        entries.add(
            PerAppEntry(
                packageName = pkg,
                label = label,
                icon = null,
                uid = appInfo.uid,
                isSystem = isSystem,
                launchable = pkg in launchable,
            ),
        )
    }
    val collator = runCatching { Collator.getInstance(Locale.CHINA) }.getOrNull()
    return if (collator != null) {
        entries.sortedWith { a, b -> collator.compare(a.label, b.label) }
    } else {
        entries.sortedBy { it.label.lowercase(Locale.ROOT) }
    }
}

/** Loaded lazily per visible row so opening the dialog with hundreds of apps is instant. */
private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? = runCatching {
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    val info = pm.getApplicationInfo(packageName, 0)
    info.loadIcon(pm).toBitmap(width = 80, height = 80).asImageBitmap()
}.getOrNull()
