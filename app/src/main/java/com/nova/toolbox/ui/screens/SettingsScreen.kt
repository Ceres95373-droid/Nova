package com.nova.toolbox.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.AppearanceSettings
import com.nova.toolbox.data.DnsSettings
import com.nova.toolbox.data.defaultRouteRules
import com.nova.toolbox.data.modeLabel
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.engine.EngineStatus
import com.nova.toolbox.ui.NovaTabs
import com.nova.toolbox.ui.components.NovaCard
import com.nova.toolbox.ui.components.BrandIcon
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.components.NovaPageTitle
import com.nova.toolbox.ui.components.NovaSwitch
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PastelIcon
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.SectionTitle
import com.nova.toolbox.ui.components.SettingRow
import com.nova.toolbox.ui.components.TagPill
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.i18n.I18n
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Danger
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.OnInkMuted
import com.nova.toolbox.ui.theme.Latte
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.PeachSoft
import com.nova.toolbox.ui.theme.Sage
import com.nova.toolbox.ui.theme.SageDeep
import io.nekohasekai.libbox.Libbox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class SettingsConfirm(
    val title: String,
    val message: String,
    val confirmText: String = "确定",
    val action: () -> Unit,
)

@Composable
fun SettingsScreen(onOpenTab: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val repo = NovaGraph.repo
    val data by repo.data.collectAsStateWithLifecycle()
    val engineState by NovaGraph.engine.state.collectAsStateWithLifecycle()
    val snapshots by repo.snapshots.collectAsStateWithLifecycle()
    val aiBaseline by repo.aiBaseline.collectAsStateWithLifecycle()
    val aiBaselineAt = aiBaseline?.createdAt ?: 0L

    val settings = data.settings
    val logs = engineState.logs
    val activeProfile = data.profiles.firstOrNull { it.id == settings.activeProfileId }
    val latestSnapshot = snapshots.firstOrNull()

    var showMtuDialog by remember { mutableStateOf(false) }
    var showLogLevelDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showThemeStudio by remember { mutableStateOf(false) }
    var showSpeedTest by remember { mutableStateOf(false) }
    var showTestUrlDialog by remember { mutableStateOf(false) }
    var showBrandStudio by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<SettingsConfirm?>(null) }

    val kernelLabel = remember {
        val raw = runCatching { Libbox.version() }.getOrNull()?.trim().orEmpty()
        when {
            raw.isEmpty() -> "sing-box 1.14.9"
            raw.startsWith("sing-box", ignoreCase = true) -> raw
            else -> "sing-box $raw"
        }
    }

    val statusLabel = when (engineState.status) {
        EngineStatus.STARTED -> "已连接"
        EngineStatus.STARTING -> "正在连接"
        EngineStatus.STOPPING -> "正在断开"
        EngineStatus.STOPPED -> "未连接"
    }
    val statusTagBg = when (engineState.status) {
        EngineStatus.STARTED -> Sage
        EngineStatus.STARTING, EngineStatus.STOPPING -> Butter
        EngineStatus.STOPPED -> CreamMuted
    }
    val statusTagFg = when (engineState.status) {
        EngineStatus.STARTED -> SageDeep
        EngineStatus.STARTING, EngineStatus.STOPPING -> CaramelDeep
        EngineStatus.STOPPED -> Mocha
    }
    val statusIconBg = when (engineState.status) {
        EngineStatus.STARTED -> Sage
        EngineStatus.STARTING, EngineStatus.STOPPING -> Butter
        EngineStatus.STOPPED -> Peach
    }
    val statusIconTint = when (engineState.status) {
        EngineStatus.STARTED -> SageDeep
        EngineStatus.STARTING, EngineStatus.STOPPING, EngineStatus.STOPPED -> CaramelDeep
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NovaPageTitle(title = "设置", subtitle = "连接、分流与 AI")

        // ------------------------------------------------------------ status card
        NovaCard(color = Ink, corner = 28.dp, padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelIcon(
                    icon = Icons.Rounded.Security,
                    tint = statusIconTint,
                    background = statusIconBg,
                    size = 46.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nova VPN · $statusLabel",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = (activeProfile?.let { "${it.name} · ${protocolLabel(it.type)}" } ?: "尚未选择节点") +
                            " · ${modeLabel(settings.mode)}模式",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnInkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                TagPill(text = statusLabel, container = statusTagBg, content = statusTagFg)
            }
        }

        // ------------------------------------------------------- language
        NovaCard {
            SettingRow(
                title = "语言",
                subtitle = "应用界面语言 · 立即生效并自动保存",
                onClick = { showLanguageDialog = true },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = I18n.nativeName(settings.language),
                            style = MaterialTheme.typography.labelLarge,
                            color = CaramelDeep,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "选择语言",
                            tint = Latte,
                        )
                    }
                },
            )
        }

        // ------------------------------------------------------- appearance / theme
        NovaCard(corner = 28.dp, padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelIcon(
                    icon = Icons.Rounded.Palette,
                    tint = CaramelDeep,
                    background = Butter,
                    size = 42.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("外观与配色", style = MaterialTheme.typography.titleMedium, color = Espresso)
                    Text(
                        "深色 / 浅色 · 配色 · 每页独立背景、矩形与排版",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
                    PillButton(
                        text = label,
                        selected = data.appearance.mode == mode,
                        onClick = { repo.updateAppearance { it.copy(mode = mode) } },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = "主题与配色工作室",
                    icon = Icons.Rounded.Palette,
                    selected = true,
                    onClick = { showThemeStudio = true },
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "一键重置原版",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = {
                        repo.updateAppearance { AppearanceSettings() }
                        SettingsToast(context, "已恢复原版外观")
                    },
                    modifier = Modifier.weight(1f),
                    containerColor = CreamMuted,
                )
            }
        }

        // -------------------------------------------------------------- connection
        NovaCard {
            SettingRow(
                title = "软件名称与图标",
                subtitle = "直接修改 Nova 内显示的名称与头像图标，并可导出当前图标到相册供桌面自定义选用",
                onClick = { showBrandStudio = true },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "编辑软件名称与图标",
                        tint = Latte,
                    )
                },
            )
        }

        SectionTitle(title = "连接")
        NovaCard {
            SettingRow(
                title = "IPv6",
                subtitle = "允许流量使用 IPv6 网络",
                trailing = {
                    NovaSwitch(
                        checked = settings.ipv6,
                        onCheckedChange = { checked ->
                            repo.updateSettings { s -> s.copy(ipv6 = checked) }
                        },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "允许绕过 VPN",
                subtitle = "允许部分应用不经过 Nova 直接联网",
                trailing = {
                    NovaSwitch(
                        checked = settings.allowBypass,
                        onCheckedChange = { checked ->
                            repo.updateSettings { s -> s.copy(allowBypass = checked) }
                        },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "流量嗅探",
                subtitle = "识别域名与协议，让分流更准确",
                trailing = {
                    NovaSwitch(
                        checked = settings.sniff,
                        onCheckedChange = { checked ->
                            repo.updateSettings { s -> s.copy(sniff = checked) }
                        },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "严格路由",
                subtitle = "可能影响部分应用的网络",
                trailing = {
                    NovaSwitch(
                        checked = settings.strictRoute,
                        onCheckedChange = { checked ->
                            repo.updateSettings { s -> s.copy(strictRoute = checked) }
                        },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "MTU",
                subtitle = "单个数据包的最大体积，默认 9000",
                onClick = { showMtuDialog = true },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${settings.mtu}",
                            style = MaterialTheme.typography.labelLarge,
                            color = CaramelDeep,
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "编辑 MTU",
                            tint = Latte,
                        )
                    }
                },
            )
            SettingsDivider()
            SettingRow(
                title = "日志等级",
                subtitle = "sing-box 内核输出日志的详细程度",
                onClick = { showLogLevelDialog = true },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TagPill(
                            text = SettingsLogLevelLabel(settings.logLevel),
                            container = Butter,
                            content = CaramelDeep,
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "选择日志等级",
                            tint = Latte,
                        )
                    }
                },
            )
        }

        // ------------------------------------------------------------- per-app proxy
        SectionTitle(title = "分应用代理")
        NovaCard {
            SettingRow(
                title = "分应用代理",
                subtitle = when (settings.perAppMode) {
                    "include" -> "代理模式 · 仅 ${settings.perAppPackages.size} 个应用经过 Nova VPN"
                    "exclude" -> "绕过模式 · ${settings.perAppPackages.size} 个应用绕过 VPN，其余走 Nova"
                    else -> "已关闭 · 点击进入可按应用开关、自动选择需要代理的应用"
                },
                onClick = { showAppPicker = true },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TagPill(
                            text = when (settings.perAppMode) {
                                "include" -> "代理"
                                "exclude" -> "绕过"
                                else -> "关闭"
                            },
                            container = if (settings.perAppMode == "off") CreamMuted else Butter,
                            content = if (settings.perAppMode == "off") Mocha else CaramelDeep,
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "打开分应用代理设置",
                            tint = Latte,
                        )
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = Latte,
                    modifier = Modifier.padding(top = 2.dp).size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "进入后可选关闭/代理/绕过，搜索应用、显示系统应用、一键自动选择需要代理的应用。Nova 自身始终受保护，不会出现在列表中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
            }
        }

        // ------------------------------------------------------------ AI & snapshots
        SectionTitle(title = "AI 与快照")
        NovaCard {
            SettingRow(
                title = "AI 服务商与模型",
                subtitle = "26 家主流服务商、模型目录与思考档位",
                onClick = { onOpenTab(NovaTabs.AI) },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "打开 AI 页面",
                        tint = Latte,
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "清空当前对话",
                subtitle = "只清空当前会话；历史对话可在 AI 页的对话记录里管理",
                onClick = {
                    confirm = SettingsConfirm(
                        title = "清空当前对话",
                        message = "只清空当前会话的消息，其他历史对话不受影响。此操作无法恢复。",
                        confirmText = "清空",
                    ) {
                        NovaGraph.ai.clearChat()
                        SettingsToast(context, "已清空当前对话")
                    }
                },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "清空当前对话",
                        tint = Latte,
                    )
                },
            )
        }
        NovaCard {
            SettingRow(
                title = "恢复默认网络设置",
                subtitle = "规则模式、内置默认分流规则、本地 DNS、关闭应用分流；保留当前节点",
                onClick = {
                    confirm = SettingsConfirm(
                        title = "恢复默认网络设置",
                        message = "将恢复规则模式（rule）、局域网/本地域名直连的内置默认规则、默认出口 proxy、默认本地 DNS，并关闭 IPv6、应用分流、严格路由；开启流量嗅探、MTU 9000、日志等级 info。当前节点、订阅、外观与 AI 配置保持不变。VPN 运行中会自动热重载。",
                        confirmText = "恢复",
                    ) {
                        repo.update { data ->
                            data.copy(
                                settings = data.settings.copy(
                                    mode = "rule",
                                    rules = defaultRouteRules(),
                                    finalOutbound = "proxy",
                                    dns = DnsSettings(),
                                    ipv6 = false,
                                    allowBypass = false,
                                    perAppMode = "off",
                                    perAppPackages = emptyList(),
                                    sniff = true,
                                    strictRoute = false,
                                    mtu = 9000,
                                    logLevel = "info",
                                ),
                            )
                        }
                        SettingsToast(context, "已恢复默认网络设置")
                    }
                },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "恢复默认网络设置",
                        tint = Latte,
                    )
                },
            )
        }
        NovaCard(color = Butter, corner = 28.dp, padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelIcon(
                    icon = Icons.Rounded.Restore,
                    tint = CaramelDeep,
                    background = CreamSurface,
                    size = 42.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (latestSnapshot != null) {
                        Text(
                            text = "最近可撤销：${latestSnapshot.label}",
                            style = MaterialTheme.typography.titleSmall,
                            color = Espresso,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${SettingsFormatTime(latestSnapshot.createdAt)} · 共 ${snapshots.size} 条快照" + if (aiBaseline != null) " · 有基线" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    } else {
                        Text(
                            text = "暂无 AI 修改快照",
                            style = MaterialTheme.typography.titleSmall,
                            color = Espresso,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "AI 修改配置前会自动保存快照，可在这里一键回滚。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                }
            }
            if (latestSnapshot != null) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PillButton(
                        text = "撤销上一轮 AI 修改",
                        icon = Icons.Rounded.Undo,
                        selected = true,
                        onClick = {
                            val label = repo.undoLastAiTurn()
                            if (label != null) {
                                SettingsToast(context, "已撤销上一轮 AI 的全部修改")
                                if (engineState.isActive) {
                                    NovaGraph.engine.reload()
                                }
                            } else {
                                SettingsToast(context, "没有可撤销的修改")
                            }
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            confirm = SettingsConfirm(
                                title = "清空快照",
                                message = "将删除全部 ${snapshots.size} 条 AI 修改快照，之后无法再撤销之前的修改。",
                                confirmText = "清空",
                            ) {
                                repo.clearSnapshots()
                                SettingsToast(context, "已清空快照")
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = "清空快照",
                            style = MaterialTheme.typography.labelLarge,
                            color = CaramelDeep,
                        )
                    }
                }
                if (aiBaseline != null) {
                    Spacer(Modifier.height(8.dp))
                    PillButton(
                        text = "撤销全部 AI 修改（回到 AI 首次修改前）",
                        icon = Icons.Rounded.Restore,
                        selected = false,
                        onClick = {
                            confirm = SettingsConfirm(
                                title = "撤销全部 AI 修改",
                                message = "将整体恢复到 AI 第一次修改之前的配置（由基线 ${SettingsFormatTime(aiBaselineAt)} 保存）。注意：AI 首次修改之后你手动做过的改动也会一起回退；历史对话与聊天记录会保留。",
                                confirmText = "全部撤销",
                            ) {
                                val label = repo.undoAllAiChanges()
                                if (label != null) {
                                    SettingsToast(context, "已恢复到 AI 首次修改之前的配置")
                                    if (engineState.isActive) {
                                        NovaGraph.engine.reload()
                                    }
                                } else {
                                    SettingsToast(context, "没有可恢复的基线")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ------------------------------------------------------------- network tools
        SectionTitle(title = "网络工具")
        NovaCard {
            SettingRow(
                title = "连接测试链接",
                subtitle = settings.testUrl.ifBlank { "https://www.gstatic.com/generate_204" },
                onClick = { showTestUrlDialog = true },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "编辑连接测试链接",
                        tint = Latte,
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "真实连接测速",
                subtitle = "经当前 VPN 节点测延迟、下载与上传速度（约 7 MB 流量）",
                onClick = { showSpeedTest = true },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "打开连接测速",
                        tint = Latte,
                    )
                },
            )
        }

        SectionTitle(title = "高级与杂项")
        NovaCard {
            SettingRow(
                title = "自动连接",
                subtitle = "开机后自动连接当前节点（需要已授予 VPN 权限并允许 Nova 自启动）",
                trailing = {
                    NovaSwitch(
                        checked = settings.autoConnect,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(autoConnect = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "获取唤醒锁",
                subtitle = "VPN 运行时保持 CPU 开启，减少熄屏后断流",
                trailing = {
                    NovaSwitch(
                        checked = settings.keepCpuAwake,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(keepCpuAwake = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "按流量计费",
                subtitle = "让系统把 Nova VPN 视为按流量计费的网络（部分应用的省流/下载行为会改变）",
                trailing = {
                    NovaSwitch(
                        checked = settings.metered,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(metered = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "隐藏最近任务列表",
                subtitle = "从多任务界面隐藏 Nova（重新打开应用后生效）",
                trailing = {
                    NovaSwitch(
                        checked = settings.hideFromRecents,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(hideFromRecents = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "网络变化时重置出站连接",
                subtitle = "切换 Wi-Fi / 移动网络后自动重载内核，清掉旧连接",
                trailing = {
                    NovaSwitch(
                        checked = settings.resetOutboundOnNetworkChange,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(resetOutboundOnNetworkChange = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "屏幕唤醒时重置出站连接",
                subtitle = "亮屏后重载内核，改善锁屏一段时间后连接卡顿",
                trailing = {
                    NovaSwitch(
                        checked = settings.resetOutboundOnScreenWake,
                        onCheckedChange = { checked -> repo.updateSettings { s -> s.copy(resetOutboundOnScreenWake = checked) } },
                    )
                },
            )
            SettingsDivider()
            SettingRow(
                title = "清除缓存",
                subtitle = "清除临时缓存文件；不会删除节点、订阅、聊天或设置",
                onClick = {
                    confirm = SettingsConfirm(
                        title = "清除缓存",
                        message = "将清除 Nova 的缓存文件（不会删除节点、订阅、聊天记录、API Key 或任何设置）。",
                        confirmText = "清除",
                    ) {
                        val freed = clearNovaCache(context)
                        SettingsToast(context, if (freed > 0) "已清除缓存 ${"%.1f".format(freed / 1024.0 / 1024.0)} MB" else "缓存已经是空的")
                    }
                },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "清除缓存",
                        tint = Latte,
                    )
                },
            )
        }

        // ------------------------------------------------------------- connection logs
        SectionTitle(title = "连接日志", action = "查看", onAction = { showLogsDialog = true })
        NovaCard {
            if (logs.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PastelIcon(
                        icon = Icons.Rounded.Description,
                        tint = Mocha,
                        background = CreamMuted,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("暂无连接日志", style = MaterialTheme.typography.titleSmall, color = Espresso)
                        Text(
                            text = "连接 VPN 后，这里会显示 sing-box 内核最近的输出。",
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
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    logs.takeLast(5).forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            color = Mocha,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "显示最近 5 条 · 共 ${logs.size} 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
            }
        }

        // ----------------------------------------------------------------- about
        SectionTitle(title = "关于")
        NovaCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandIcon(iconRef = data.appearance.brandIcon, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${data.appearance.brandName.ifBlank { "Nova" }} ${com.nova.toolbox.BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleLarge,
                        color = Espresso,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "界面：Material 3 · 支持主题与页面自定义",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SettingsDivider()
            SettingsInfoRow(title = "内核", value = kernelLabel)
            SettingsDivider()
            SettingsInfoRow(title = "许可证", value = "sing-box (GPLv3)")
            SettingsDivider()
            SettingsInfoRow(title = "配置存储", value = "仅保存在本机")
        }
    }

    // ------------------------------------------------------------------ dialogs
    if (showMtuDialog) {
        SettingsMtuDialog(
            initial = settings.mtu,
            onDismiss = { showMtuDialog = false },
            onSave = { mtu ->
                repo.updateSettings { s -> s.copy(mtu = mtu) }
                showMtuDialog = false
                SettingsToast(context, "MTU 已更新为 $mtu")
            },
        )
    }

    if (showLogLevelDialog) {
        SettingsLogLevelDialog(
            current = settings.logLevel,
            onDismiss = { showLogLevelDialog = false },
            onSave = { level ->
                repo.updateSettings { s -> s.copy(logLevel = level) }
                showLogLevelDialog = false
                SettingsToast(context, "日志等级已设为${SettingsLogLevelLabel(level)}")
            },
        )
    }

    if (showAppPicker) {
        PerAppProxyDialog(
            initialMode = settings.perAppMode,
            initialSelected = settings.perAppPackages.toSet(),
            onDismiss = { showAppPicker = false },
            onSave = { mode, packages ->
                repo.updateSettings { s -> s.copy(perAppMode = mode, perAppPackages = packages.filter { it != context.packageName }.sorted()) }
                showAppPicker = false
                SettingsToast(context, if (mode == "off") "已关闭分应用代理" else "分应用代理已保存：${if (mode == "include") "代理" else "绕过"} ${packages.size} 个应用")
            },
        )
    }

    if (showSpeedTest) {
        SpeedTestDialog(onDismiss = { showSpeedTest = false })
    }

    if (showTestUrlDialog) {
        TestUrlDialog(
            current = settings.testUrl,
            onDismiss = { showTestUrlDialog = false },
            onSave = { url ->
                repo.updateSettings { s -> s.copy(testUrl = url) }
                showTestUrlDialog = false
                SettingsToast(context, "连接测试链接已更新")
            },
        )
    }

    if (showBrandStudio) {
        BrandStudioDialog(onDismiss = { showBrandStudio = false })
    }

    if (showLanguageDialog) {
        LanguageDialog(
            current = settings.language,
            onDismiss = { showLanguageDialog = false },
            onSelect = { code ->
                repo.updateSettings { it.copy(language = code) }
                I18n.applyLanguage(code)
                showLanguageDialog = false
                Toast.makeText(context, I18n.tr("语言已切换"), Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showLogsDialog) {
        SettingsLogsDialog(
            logs = logs,
            onDismiss = { showLogsDialog = false },
            onCopy = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Nova 连接日志", logs.joinToString("\n")))
                    SettingsToast(context, "连接日志已复制")
                } else {
                    SettingsToast(context, "无法访问剪贴板")
                }
            },
            onClear = {
                NovaGraph.engine.clearLogs()
                SettingsToast(context, "已清空连接日志")
            },
        )
    }

    confirm?.let { pending ->
        NovaDialog(
            title = pending.title,
            onDismiss = { confirm = null },
            confirmText = pending.confirmText,
            onConfirm = {
                pending.action()
                confirm = null
            },
        ) {
            Text(pending.message, style = MaterialTheme.typography.bodyMedium, color = Mocha)
        }
    }

    if (showThemeStudio) {
        ThemeStudioDialog(onDismiss = { showThemeStudio = false })
    }
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

@Composable
private fun SettingsMtuDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(initial.toString()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 1280..65535
    NovaDialog(
        title = "MTU",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = valid,
        onConfirm = {
            if (valid && parsed != null) onSave(parsed)
        },
    ) {
        Text(
            text = "MTU 是单个数据包的最大体积，默认 9000。仅在网络异常时尝试调低（如 1400）。",
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
        )
        NovaTextField(
            value = text,
            onValueChange = { input -> text = input.filter { it.isDigit() }.take(5) },
            label = "MTU",
            placeholder = "1280 – 65535",
            keyboardType = KeyboardType.Number,
        )
        if (!valid) {
            Text(
                text = "请输入 1280 – 65535 之间的整数",
                style = MaterialTheme.typography.bodySmall,
                color = Danger,
            )
        }
    }
}

@Composable
private fun SettingsLogLevelDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var selected by remember { mutableStateOf(current) }
    NovaDialog(
        title = "日志等级",
        onDismiss = onDismiss,
        confirmText = "保存",
        onConfirm = { onSave(selected) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = "调试",
                    selected = selected == "debug",
                    onClick = { selected = "debug" },
                    modifier = Modifier.weight(1f),
                    containerColor = CreamMuted,
                )
                PillButton(
                    text = "信息",
                    selected = selected == "info",
                    onClick = { selected = "info" },
                    modifier = Modifier.weight(1f),
                    containerColor = CreamMuted,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = "警告",
                    selected = selected == "warn",
                    onClick = { selected = "warn" },
                    modifier = Modifier.weight(1f),
                    containerColor = CreamMuted,
                )
                PillButton(
                    text = "错误",
                    selected = selected == "error",
                    onClick = { selected = "error" },
                    modifier = Modifier.weight(1f),
                    containerColor = CreamMuted,
                )
            }
            Text(
                text = "当前：${SettingsLogLevelLabel(selected)}。${SettingsLogLevelDescription(selected)}",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
        }
    }
}

@Composable
private fun SettingsLogsDialog(
    logs: List<String>,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    NovaDialog(title = "连接日志", onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillButton(
                text = "复制",
                icon = Icons.Rounded.ContentCopy,
                onClick = onCopy,
                enabled = logs.isNotEmpty(),
                containerColor = CreamMuted,
            )
            PillButton(
                text = "清空",
                icon = Icons.Rounded.DeleteOutline,
                onClick = onClear,
                enabled = logs.isNotEmpty(),
                containerColor = CreamMuted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${logs.size} 条",
                style = MaterialTheme.typography.labelMedium,
                color = Mocha,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CreamBg)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                text = if (logs.isEmpty()) "暂无连接日志" else logs.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = if (logs.isEmpty()) FontFamily.SansSerif else FontFamily.Monospace,
                    fontSize = if (logs.isEmpty()) 13.sp else 11.sp,
                    lineHeight = 17.sp,
                ),
                color = if (logs.isEmpty()) Mocha else Espresso,
            )
        }
        Text(
            text = "日志可能包含节点地址等敏感信息，分享前请注意。",
            style = MaterialTheme.typography.bodySmall,
            color = Latte,
        )
    }
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        thickness = 1.dp,
        color = OutlineSoft,
    )
}

@Composable
private fun SettingsInfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = Espresso,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = Mocha,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun SettingsLogLevelLabel(level: String): String = when (level) {
    "debug" -> "调试"
    "info" -> "信息"
    "warn" -> "警告"
    "error" -> "错误"
    else -> level
}

private fun SettingsLogLevelDescription(level: String): String = when (level) {
    "debug" -> "输出最详细的调试信息，适合排查连接问题。"
    "info" -> "默认级别，记录连接与关键事件。"
    "warn" -> "只记录警告与错误，日志更精简。"
    "error" -> "只记录错误信息，日志最少。"
    else -> ""
}

private fun SettingsPerAppCaption(mode: String): String = when (mode) {
    "include" -> "白名单：只有选中的应用经过 Nova VPN，其余应用直接联网。"
    "exclude" -> "黑名单：选中的应用绕过 Nova VPN，其余应用经过 VPN。"
    else -> "关闭后，所有应用都按路由规则与当前模式决定走向。"
}

private fun SettingsFormatTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

private fun SettingsToast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}


@Composable
private fun TestUrlDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    NovaDialog(
        title = "连接测试链接",
        onDismiss = onDismiss,
        confirmText = "保存",
        onConfirm = {
            val url = value.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                error = "请输入以 http:// 或 https:// 开头的完整链接"
            } else {
                onSave(url)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "用于测速的 HTTP 延迟测试，也是 AI 工具 test_connection 的默认目标。建议使用返回 204 的小型链接（例如 https://www.gstatic.com/generate_204 或 https://cp.cloudflare.com/generate_204）。下载与上传测速仍使用 Cloudflare 端点。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            NovaTextField(
                value = value,
                onValueChange = {
                    value = it.trim()
                    error = null
                },
                label = "测试链接 URL",
                placeholder = "https://www.gstatic.com/generate_204",
                keyboardType = KeyboardType.Uri,
            )
            if (error != null) {
                Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Danger)
            }
            PillButton(
                text = "恢复默认链接",
                selected = false,
                onClick = {
                    value = "https://www.gstatic.com/generate_204"
                    error = null
                },
                containerColor = CreamMuted,
            )
        }
    }
}

private fun clearNovaCache(context: Context): Long {
    var freed = 0L
    val dirs = runCatching { listOf(context.cacheDir, context.codeCacheDir) }.getOrDefault(listOf(context.cacheDir))
    for (dir in dirs) {
        val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
        for (child in children) {
            val size = runCatching { child.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
            val deleted = runCatching { child.deleteRecursively() }.getOrDefault(false)
            if (deleted) freed += size
        }
    }
    return freed
}


@Composable
private fun LanguageDialog(
    current: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    NovaDialog(
        title = I18n.tr("选择语言"),
        onDismiss = onDismiss,
        confirmText = I18n.tr("取消"),
        onConfirm = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            I18n.languages.forEach { lang ->
                val selected = lang.code == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) PeachSoft else CreamMuted)
                        .clickable { onSelect(lang.code) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        androidx.compose.material3.Text(
                            text = lang.nativeName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Espresso,
                        )
                        androidx.compose.material3.Text(
                            text = lang.englishName,
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                    if (selected) {
                        Text("✓", style = MaterialTheme.typography.titleMedium, color = CaramelDeep)
                    }
                }
            }
        }
    }
}
