package com.nova.toolbox.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.Profile
import com.nova.toolbox.data.bytesLabel
import com.nova.toolbox.data.modeLabel
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.data.speedLabel
import com.nova.toolbox.engine.EngineState
import com.nova.toolbox.engine.EngineStatus
import com.nova.toolbox.ui.NovaTabs
import com.nova.toolbox.ui.components.NovaCard
import com.nova.toolbox.ui.components.NodeAvatar
import com.nova.toolbox.ui.components.BrandIcon
import com.nova.toolbox.ui.components.PastelIcon
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.SectionTitle
import com.nova.toolbox.ui.components.TagPill
import com.nova.toolbox.ui.rememberNovaConnectAction
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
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
import kotlinx.coroutines.delay
import java.util.Locale

private val HOME_MODES = listOf("rule", "global", "direct")

@Composable
private fun homePastels(): List<Pair<Color, Color>> = listOf(
    Peach to CaramelDeep,
    Butter to CaramelDeep,
    Sage to SageDeep,
    Mist to MistDeep,
    Lilac to LilacDeep,
    Rose to RoseDeep,
)

/**
 * Nova home dashboard: wordmark, hero connect card, live traffic tiles, active node,
 * quick actions, an AI banner and either a live log preview or a cream tip.
 */
@Composable
fun HomeScreen(onOpenTab: (Int) -> Unit) {
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val engine by NovaGraph.engine.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activeProfile = data.profiles.firstOrNull { it.id == data.settings.activeProfileId }
    val connect = rememberNovaConnectAction(
        onDenied = {
            Toast.makeText(context, "未授予 VPN 权限，无法建立连接", Toast.LENGTH_SHORT).show()
        },
    )

    // Ticks once a second while connected so the uptime label stays fresh.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showSpeedTest by remember { mutableStateOf(false) }
    LaunchedEffect(engine.isRunning) {
        while (engine.isRunning) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val openNodes: () -> Unit = { onOpenTab(NovaTabs.NODES) }

    Box(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 120.dp),
        ) {
            HomeHeader(
                brandName = data.appearance.brandName,
                brandIcon = data.appearance.brandIcon,
                onOpenSpeedTest = { showSpeedTest = true },
                onOpenAi = { onOpenTab(NovaTabs.AI) },
            )

            Spacer(Modifier.height(16.dp))

            HeroCard(
                engine = engine,
                activeProfile = activeProfile,
                mode = data.settings.mode,
                onModeChange = { mode -> NovaGraph.repo.setMode(mode) },
                onConnect = {
                    if (activeProfile == null) {
                        Toast.makeText(context, "请先在「节点」页选择节点", Toast.LENGTH_SHORT).show()
                        onOpenTab(NovaTabs.NODES)
                    } else {
                        connect()
                    }
                },
                onDisconnect = { NovaGraph.engine.stop() },
            )

            Spacer(Modifier.height(14.dp))
            TrafficRow(engine = engine)

            Spacer(Modifier.height(14.dp))
            StatRow(engine = engine, now = now)

            Spacer(Modifier.height(18.dp))
            SectionTitle(
                title = "当前节点",
                action = if (data.profiles.isNotEmpty()) "全部节点" else null,
                onAction = if (data.profiles.isNotEmpty()) openNodes else null,
            )
            CurrentNodeCard(profile = activeProfile, onOpenNodes = openNodes)

            Spacer(Modifier.height(18.dp))
            SectionTitle(title = "快捷入口")
            QuickActions(onOpenTab = onOpenTab)

            Spacer(Modifier.height(14.dp))
            AiBanner(onClick = { onOpenTab(NovaTabs.AI) })

            Spacer(Modifier.height(14.dp))
            LogOrTipCard(engine = engine, hasProfiles = data.profiles.isNotEmpty())
        }
    }

    if (showSpeedTest) {
        SpeedTestDialog(onDismiss = { showSpeedTest = false })
    }
}

// ------------------------------------------------------------------------- header

@Composable
private fun HomeHeader(brandName: String, brandIcon: String, onOpenSpeedTest: () -> Unit, onOpenAi: () -> Unit) {
    val name = brandName.trim().ifBlank { "Nova" }
    val fontSize = when {
        name.length > 12 -> 28.sp
        name.length > 8 -> 34.sp
        name.length > 5 -> 40.sp
        else -> 46.sp
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = fontSize, lineHeight = (fontSize.value * 1.1f).sp),
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Caramel,
                    modifier = Modifier
                        .size(22.dp)
                        .offset(y = (-16).dp),
                )
            }
            Text(
                text = "轻巧好用的网络管家",
                style = MaterialTheme.typography.bodyMedium,
                color = Mocha,
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(CreamSurface)
                .border(1.dp, OutlineSoft, CircleShape)
                .clickable(onClick = onOpenSpeedTest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = "连接测速",
                tint = Espresso,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenAi),
            contentAlignment = Alignment.Center,
        ) {
            if (brandIcon.startsWith("file:")) {
                BrandIcon(iconRef = brandIcon, size = 50.dp)
            } else {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .background(Lilac),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "$name AI",
                        tint = LilacDeep,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------- hero card

@Composable
private fun StatusPill(engine: EngineState) {
    val label: String
    val dot: Color
    when (engine.status) {
        EngineStatus.STARTED -> {
            label = "已连接"
            dot = SageDeep
        }
        EngineStatus.STARTING -> {
            label = "连接中…"
            dot = Caramel
        }
        EngineStatus.STOPPING -> {
            label = "正在断开"
            dot = Latte
        }
        EngineStatus.STOPPED -> {
            label = "已断开"
            dot = Latte
        }
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CreamSurface)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = Espresso,
        )
    }
}

@Composable
private fun HeroCard(
    engine: EngineState,
    activeProfile: Profile?,
    mode: String,
    onModeChange: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(PeachSoft, Butter)))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(engine = engine)
            Spacer(Modifier.weight(1f))
            Text(
                text = "${modeLabel(mode)}模式",
                style = MaterialTheme.typography.labelMedium,
                color = CaramelDeep,
            )
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = activeProfile?.name ?: "未选择节点",
            style = MaterialTheme.typography.headlineMedium,
            color = Espresso,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (activeProfile != null) {
                "${protocolLabel(activeProfile.type)} • ${activeProfile.server}:${activeProfile.port}"
            } else {
                "去「节点」页导入或选择一个节点"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Mocha,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HOME_MODES.forEach { key ->
                PillButton(
                    text = modeLabel(key),
                    selected = mode == key,
                    onClick = { onModeChange(key) },
                    modifier = Modifier.weight(1f),
            selectedColor = Ink,
                    selectedContent = Color.White,
                    containerColor = CreamSurface.copy(alpha = 0.72f),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        BigConnectButton(engine = engine, onConnect = onConnect, onDisconnect = onDisconnect)

        val error = engine.error
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Rose)
                    .padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = RoseDeep,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseDeep,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BigConnectButton(
    engine: EngineState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val connected = engine.isActive || engine.isStopping
    val label = when {
        engine.isStopping -> "正在断开…"
        engine.isActive -> "断开连接"
        else -> "一键连接"
    }
    val busy = engine.status == EngineStatus.STARTING || engine.isStopping
    val background = if (connected) CreamSurface else Ink
    val foreground = if (connected) Espresso else Color.White

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(enabled = !engine.isStopping) {
                if (connected) onDisconnect() else onConnect()
            }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = foreground,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = if (connected) Icons.Rounded.Stop else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = foreground,
        )
    }
}

// -------------------------------------------------------------------- traffic tiles

@Composable
private fun TrafficRow(engine: EngineState) {
    val live = engine.isRunning
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TrafficCard(
            modifier = Modifier.weight(1f),
            background = Mist,
            icon = Icons.Rounded.ArrowUpward,
            iconTint = MistDeep,
            title = "上传",
            speed = if (live) speedLabel(engine.uplink) else "0 B/s",
            total = "累计 ${if (live) bytesLabel(engine.uplinkTotal) else "0 B"}",
        )
        TrafficCard(
            modifier = Modifier.weight(1f),
            background = Sage,
            icon = Icons.Rounded.ArrowDownward,
            iconTint = SageDeep,
            title = "下载",
            speed = if (live) speedLabel(engine.downlink) else "0 B/s",
            total = "累计 ${if (live) bytesLabel(engine.downlinkTotal) else "0 B"}",
        )
    }
}

@Composable
private fun TrafficCard(
    background: Color,
    icon: ImageVector,
    iconTint: Color,
    title: String,
    speed: String,
    total: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(background)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CreamSurface.copy(alpha = 0.75f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = iconTint,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = speed,
            style = MaterialTheme.typography.headlineSmall,
            color = Espresso,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = total,
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatRow(engine: EngineState, now: Long) {
    val running = engine.isRunning
    val connections = if (running) engine.connectionsIn + engine.connectionsOut else 0
    val uptime = if (running && engine.startedAt > 0L) formatHomeUptime(now - engine.startedAt) else "--:--:--"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StatCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Speed,
            iconTint = CaramelDeep,
            iconBackground = Butter,
            label = "连接数",
            value = connections.toString(),
            hint = if (running) "入 ${engine.connectionsIn} · 出 ${engine.connectionsOut}" else "尚未连接",
        )
        StatCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Timer,
            iconTint = LilacDeep,
            iconBackground = Lilac,
            label = "已运行",
            value = uptime,
            hint = if (running) "保持在线" else "连接后开始计时",
        )
    }
}

@Composable
private fun StatCard(
    icon: ImageVector,
    iconTint: Color,
    iconBackground: Color,
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(CreamSurface)
            .border(1.dp, OutlineSoft, shape)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(iconBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Mocha,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = Espresso,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = Latte,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------------- current node

@Composable
private fun HomeInitialBadge(name: String, type: String, size: Dp = 46.dp) {
    NodeAvatar(name = name, seed = name + type, size = size)
}

@Composable
private fun homeNodePastel(key: String): Pair<Color, Color> {
    val pastels = homePastels()
    val index = (key.hashCode() and 0x7fffffff) % pastels.size
    return pastels[index]
}

@Composable
private fun CurrentNodeCard(profile: Profile?, onOpenNodes: () -> Unit) {
    if (profile == null) {
        NovaCard(
            color = CreamSurface,
            corner = 26.dp,
            padding = 16.dp,
            onClick = onOpenNodes,
            border = true,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelIcon(
                    icon = Icons.Rounded.Public,
                    tint = MistDeep,
                    background = Mist,
                    size = 46.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "还没有节点",
                        style = MaterialTheme.typography.titleMedium,
                        color = Espresso,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "去导入一个吧，支持分享链接和扫码",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Latte,
                )
            }
        }
        return
    }

    NovaCard(color = CreamSurface, corner = 26.dp, padding = 14.dp, border = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HomeInitialBadge(name = profile.name, type = profile.type)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TagPill(
                        text = protocolLabel(profile.type),
                        container = Peach,
                        content = CaramelDeep,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${profile.server}:${profile.port}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            PillButton(
                text = "切换",
                onClick = onOpenNodes,
                containerColor = CreamMuted,
            )
        }
    }
}

// ------------------------------------------------------------------ quick actions

@Composable
private fun QuickActions(onOpenTab: (Int) -> Unit) {
    NovaCard(
        color = CreamSurface,
        corner = 28.dp,
        padding = 12.dp,
        border = true,
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            QuickActionTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.AltRoute,
                tint = CaramelDeep,
                background = Butter,
                label = "路由规则",
                onClick = { onOpenTab(NovaTabs.ROUTING) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Dns,
                tint = SageDeep,
                background = Sage,
                label = "DNS 设置",
                onClick = { onOpenTab(NovaTabs.ROUTING) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Refresh,
                tint = MistDeep,
                background = Mist,
                label = "订阅更新",
                onClick = { onOpenTab(NovaTabs.NODES) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Apps,
                tint = LilacDeep,
                background = Lilac,
                label = "应用分流",
                onClick = { onOpenTab(NovaTabs.SETTINGS) },
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    tint: Color,
    background: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Espresso,
            maxLines = 1,
        )
    }
}

@Composable
private fun AiBanner(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(Lilac, PeachSoft)))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(CreamSurface.copy(alpha = 0.8f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = LilacDeep,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
            text = "和 AI 管家聊聊",
                style = MaterialTheme.typography.titleMedium,
                color = Espresso,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "用一句话改路由、查日志、调 DNS",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = LilacDeep,
        )
    }
}

// ------------------------------------------------------------------ logs / tip

@Composable
private fun LogOrTipCard(engine: EngineState, hasProfiles: Boolean) {
    if (!engine.isActive || engine.logs.isEmpty()) return
    run {
        val recent = engine.logs.takeLast(3)
        NovaCard(
            color = CreamSurface,
            corner = 26.dp,
            padding = 16.dp,
            border = true,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Butter),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = CaramelDeep,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "最近日志",
                    style = MaterialTheme.typography.titleSmall,
                    color = Espresso,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "实时",
                    style = MaterialTheme.typography.labelSmall,
                    color = SageDeep,
                )
            }
            Spacer(Modifier.height(10.dp))
            recent.forEachIndexed { index, line ->
                if (index > 0) Spacer(Modifier.height(4.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    ),
                    color = if (index == recent.lastIndex) Espresso else Mocha,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatHomeUptime(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}
