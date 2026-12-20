package com.nova.toolbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.DnsRule
import com.nova.toolbox.data.DnsServer
import com.nova.toolbox.data.NovaData
import com.nova.toolbox.data.RouteRule
import com.nova.toolbox.data.actionLabel
import com.nova.toolbox.data.modeLabel
import com.nova.toolbox.data.newId
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.data.routeKindLabel
import com.nova.toolbox.engine.ConfigBuilder
import com.nova.toolbox.ui.components.NovaCard
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.components.NovaPageTitle
import com.nova.toolbox.ui.components.NovaPrimaryButton
import com.nova.toolbox.ui.components.NovaSwitch
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PastelIcon
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.SectionTitle
import com.nova.toolbox.ui.components.SettingRow
import com.nova.toolbox.ui.components.TagPill
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Danger
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.OnInkMuted
import com.nova.toolbox.ui.theme.Latte
import com.nova.toolbox.ui.theme.Lilac
import com.nova.toolbox.ui.theme.LilacDeep
import com.nova.toolbox.ui.theme.Mist
import com.nova.toolbox.ui.theme.MistDeep
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.Rose
import com.nova.toolbox.ui.theme.RoseDeep
import com.nova.toolbox.ui.theme.Sage
import com.nova.toolbox.ui.theme.SageDeep

private val RouteKinds = listOf(
    "domain_suffix", "domain_keyword", "domain", "domain_regex",
    "ip_cidr", "ip_is_private", "port", "port_range",
    "package_name", "package_name_regex", "process_name",
    "protocol", "network", "rule_set",
)

private val RouteDnsRuleKinds = listOf("domain_suffix", "domain_keyword", "domain", "domain_regex")

private val RouteDnsTypes = listOf(
    "local" to "本地",
    "udp" to "UDP",
    "tcp" to "TCP",
    "tls" to "TLS",
    "https" to "HTTPS",
    "quic" to "QUIC",
    "fakeip" to "FakeIP",
)

private val RouteDnsStrategies = listOf(
    "prefer_ipv4" to "优先 IPv4",
    "prefer_ipv6" to "优先 IPv6",
    "ipv4_only" to "仅 IPv4",
    "ipv6_only" to "仅 IPv6",
)

private data class RouteConfirm(
    val title: String,
    val message: String,
    val confirmText: String = "删除",
    val action: () -> Unit,
)

@Composable
fun RoutingScreen() {
    val repo = NovaGraph.repo
    val data by repo.data.collectAsStateWithLifecycle()
    val settings = data.settings
    val dns = settings.dns
    val rules = settings.rules
    val activeProfile = data.profiles.firstOrNull { it.id == settings.activeProfileId }

    var showPreview by remember { mutableStateOf(false) }
    var showRuleDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RouteRule?>(null) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var editingDns by remember { mutableStateOf<DnsServer?>(null) }
    var showDnsRuleDialog by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<RouteConfirm?>(null) }

    val mode = settings.mode
    val summaryTitle = when (mode) {
        "global" -> activeProfile?.let { "${it.name} · ${protocolLabel(it.type)}" } ?: "尚未选择节点"
        "direct" -> "所有流量直接连接"
        else -> if (settings.finalOutbound == "direct") {
            "直连 · 不经过代理"
        } else {
            "代理 · ${activeProfile?.name ?: "尚未选择节点"}"
        }
    }
    val summarySubtitle = when (mode) {
        "global" -> "全局模式：所有流量都经过代理节点"
        "direct" -> "直连模式：不经过任何代理节点"
        else -> "规则模式：${rules.count { it.enabled }} / ${rules.size} 条规则启用中"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NovaPageTitle(
            title = "路由",
            subtitle = "决定每一段流量怎么走",
            trailing = {
                PillButton(
                    text = "预览",
                    icon = Icons.Rounded.Visibility,
                    onClick = { showPreview = true },
                )
            },
        )

        // ------------------------------------------------------------ summary card
        NovaCard(color = Ink, corner = 28.dp, padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelIcon(
                    icon = Icons.Rounded.AltRoute,
                    tint = CaramelDeep,
                    background = Peach,
                    size = 46.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("当前出口", style = MaterialTheme.typography.labelMedium, color = OnInkMuted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summaryTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summarySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnInkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                TagPill(text = modeLabel(mode), container = Peach, content = Espresso)
            }
        }

        // --------------------------------------------------------------- mode card
        NovaCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("rule" to "规则", "global" to "全局", "direct" to "直连").forEach { (key, label) ->
                    PillButton(
                        text = label,
                        selected = mode == key,
                        onClick = { repo.setMode(key) },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = when (mode) {
                    "global" -> "所有流量都交给当前节点代理，规则与默认出口暂不生效。"
                    "direct" -> "所有流量都不经过代理，直接连接网络，规则暂不生效。"
                    else -> "按下方规则从上到下逐条匹配，命中即按规则处理；全部未命中时走默认出口。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            if (mode != "rule") {
                Spacer(Modifier.height(10.dp))
                TagPill(
                    text = "当前为${modeLabel(mode)}模式，规则暂不生效",
                    container = Butter,
                    content = CaramelDeep,
                )
            } else {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = OutlineSoft)
                Spacer(Modifier.height(12.dp))
                Text("默认出口", style = MaterialTheme.typography.titleSmall, color = Espresso)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "没有任何规则命中时，流量走这里",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        text = "代理",
                        selected = settings.finalOutbound == "proxy",
                        onClick = { repo.setFinalOutbound("proxy") },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                    PillButton(
                        text = "直连",
                        selected = settings.finalOutbound == "direct",
                        onClick = { repo.setFinalOutbound("direct") },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                }
            }
        }

        // ------------------------------------------------------------ routing rules
        SectionTitle(
            title = "路由规则",
            action = "添加",
            onAction = {
                editingRule = null
                showRuleDialog = true
            },
        )
        if (rules.isEmpty()) {
            NovaCard(corner = 26.dp, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PastelIcon(
                        icon = Icons.Rounded.AltRoute,
                        tint = Mocha,
                        background = CreamMuted,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("还没有路由规则", style = MaterialTheme.typography.titleSmall, color = Espresso)
                        Text(
                            text = "添加域名、IP 或应用规则，精细控制每一段流量。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                NovaPrimaryButton(
                    text = "添加规则",
                    onClick = {
                        editingRule = null
                        showRuleDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Add,
                )
            }
        } else {
            rules.forEachIndexed { index, rule ->
                RouteRuleCard(
                    rule = rule,
                    isFirst = index == 0,
                    isLast = index == rules.lastIndex,
                    onToggle = { checked -> repo.updateRule(rule.copy(enabled = checked)) },
                    onMoveUp = { repo.moveRule(rule.id, -1) },
                    onMoveDown = { repo.moveRule(rule.id, 1) },
                    onEdit = {
                        editingRule = rule
                        showRuleDialog = true
                    },
                    onDelete = {
                        confirm = RouteConfirm(
                            title = "删除路由规则",
                            message = "确定删除「${rule.name.ifBlank { routeKindLabel(rule.kind) }}」吗？删除后无法恢复。",
                        ) { repo.removeRule(rule.id) }
                    },
                )
            }
        }

        // --------------------------------------------------------------------- DNS
        SectionTitle(
            title = "DNS",
            action = "添加 DNS",
            onAction = {
                editingDns = null
                showDnsDialog = true
            },
        )
        NovaCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RouteFieldLabel("最终 DNS")
                Text(
                    text = "未命中分流规则的域名交给它解析",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
                Spacer(Modifier.height(2.dp))
                if (dns.servers.isEmpty()) {
                    Text(
                        text = "还没有 DNS 服务器，请先点右上角「添加 DNS」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                    )
                } else {
                    RouteFlowRow {
                        dns.servers.forEach { srv ->
                            PillButton(
                                text = srv.tag,
                                selected = dns.final == srv.tag,
                                onClick = { repo.updateDns { d -> d.copy(final = srv.tag) } },
                                containerColor = CreamMuted,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RouteFieldLabel("IP 策略")
                Text(
                    text = "域名解析结果优先选择 IPv4 还是 IPv6",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
                Spacer(Modifier.height(2.dp))
                RouteFlowRow {
                    RouteDnsStrategies.forEach { (key, label) ->
                        PillButton(
                            text = label,
                            selected = dns.strategy == key,
                            onClick = { repo.updateDns { d -> d.copy(strategy = key) } },
                            containerColor = CreamMuted,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = OutlineSoft)
            Spacer(Modifier.height(2.dp))
            SettingRow(
                title = "禁用 DNS 缓存",
                subtitle = "每次查询都重新解析，排查问题时可临时开启",
                trailing = {
                    NovaSwitch(
                        checked = dns.disableCache,
                        onCheckedChange = { checked ->
                            repo.updateDns { d -> d.copy(disableCache = checked) }
                        },
                    )
                },
            )
            SettingRow(
                title = "独立缓存",
                subtitle = "按 DNS 服务器分别缓存解析结果",
                trailing = {
                    NovaSwitch(
                        checked = dns.independentCache,
                        onCheckedChange = { checked ->
                            repo.updateDns { d -> d.copy(independentCache = checked) }
                        },
                    )
                },
            )
        }

        if (dns.servers.isEmpty()) {
            NovaCard(color = CreamMuted, corner = 22.dp, padding = 16.dp) {
                Text("还没有 DNS 服务器", style = MaterialTheme.typography.titleSmall, color = Espresso)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "点击「添加 DNS」配置本地、UDP、DoH 等 DNS 服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                )
            }
        } else {
            dns.servers.forEach { srv ->
                RouteDnsServerCard(
                    server = srv,
                    isFinal = dns.final == srv.tag,
                    canDelete = dns.servers.size > 1,
                    onEdit = {
                        editingDns = srv
                        showDnsDialog = true
                    },
                    onDelete = {
                        confirm = RouteConfirm(
                            title = "删除 DNS 服务器",
                            message = "删除「${srv.tag}」后，指向它的 DNS 分流规则也会一并移除。",
                        ) { repo.removeDnsServer(srv.tag) }
                    },
                )
            }
        }

        // --------------------------------------------------------------- DNS rules
        SectionTitle(
            title = "DNS 分流规则",
            action = "添加",
            onAction = { showDnsRuleDialog = true },
        )
        if (dns.rules.isEmpty()) {
            NovaCard(color = CreamMuted, corner = 22.dp, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PastelIcon(
                        icon = Icons.Rounded.CallSplit,
                        tint = LilacDeep,
                        background = Lilac,
                        size = 38.dp,
                        iconSize = 19.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("还没有 DNS 分流规则", style = MaterialTheme.typography.titleSmall, color = Espresso)
                        Text(
                            text = "未命中规则的域名全部交给最终 DNS 解析。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                }
            }
        } else {
            dns.rules.forEach { dnsRule ->
                RouteDnsRuleCard(
                    rule = dnsRule,
                    onToggle = { checked ->
                        repo.updateDns { d ->
                            d.copy(rules = d.rules.map { if (it.id == dnsRule.id) it.copy(enabled = checked) else it })
                        }
                    },
                    onDelete = {
                        confirm = RouteConfirm(
                            title = "删除 DNS 规则",
                            message = "确定删除「${dnsRule.name.ifBlank { routeKindLabel(dnsRule.kind) }}」吗？",
                        ) { repo.removeDnsRule(dnsRule.id) }
                    },
                )
            }
        }

        Text(
            text = "修改会立即保存，VPN 下次连接或重载时生效。",
            style = MaterialTheme.typography.bodySmall,
            color = Latte,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 4.dp),
        )
    }

    // ------------------------------------------------------------------ dialogs
    if (showPreview) {
        RouteConfigPreviewDialog(data = data, onDismiss = { showPreview = false })
    }

    if (showRuleDialog) {
        key(editingRule?.id) {
            RouteRuleDialog(
                initial = editingRule,
                onDismiss = { showRuleDialog = false },
                onSave = { rule ->
                    val existing = editingRule
                    if (existing == null) {
                        repo.addRule(rule)
                    } else {
                        repo.updateRule(rule.copy(id = existing.id))
                    }
                    showRuleDialog = false
                    editingRule = null
                },
            )
        }
    }

    if (showDnsDialog) {
        key(editingDns?.tag) {
            RouteDnsServerDialog(
                initial = editingDns,
                existingTags = dns.servers.map { it.tag },
                onDismiss = { showDnsDialog = false },
                onSave = { updated ->
                    val original = editingDns
                    if (original != null && original.tag != updated.tag) {
                        // Tag changed: rename in place and keep final / rule references pointing at it.
                        repo.updateDns { d ->
                            d.copy(
                                servers = d.servers.map { if (it.tag == original.tag) updated else it },
                                final = if (d.final == original.tag) updated.tag else d.final,
                                rules = d.rules.map {
                                    if (it.server == original.tag) it.copy(server = updated.tag) else it
                                },
                            )
                        }
                    } else {
                        repo.addOrUpdateDnsServer(updated)
                    }
                    showDnsDialog = false
                    editingDns = null
                },
            )
        }
    }

    if (showDnsRuleDialog) {
        RouteDnsRuleDialog(
            servers = dns.servers,
            defaultServer = dns.final,
            onDismiss = { showDnsRuleDialog = false },
            onSave = { dnsRule ->
                repo.addDnsRule(dnsRule)
                showDnsRuleDialog = false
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
}

// ---------------------------------------------------------------------------
// Route rule card
// ---------------------------------------------------------------------------

@Composable
private fun RouteRuleCard(
    rule: RouteRule,
    isFirst: Boolean,
    isLast: Boolean,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val isReject = rule.action == "reject"
    val isDirect = !isReject && rule.outbound == "direct"
    val soft = when {
        isReject -> Rose
        isDirect -> Sage
        else -> Peach
    }
    val deep = when {
        isReject -> RoseDeep
        isDirect -> SageDeep
        else -> CaramelDeep
    }
    val icon = when {
        isReject -> Icons.Rounded.Block
        isDirect -> Icons.Rounded.Wifi
        else -> Icons.Rounded.Public
    }
    NovaCard(corner = 22.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PastelIcon(icon = icon, tint = deep, background = soft, size = 38.dp, iconSize = 19.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rule.name.ifBlank { routeKindLabel(rule.kind) },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (rule.enabled) Espresso else Latte,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rule.value.ifBlank {
                        if (rule.kind == "ip_is_private") "匹配私有与保留 IP 地址" else "未填写匹配内容"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            NovaSwitch(checked = rule.enabled, onCheckedChange = onToggle)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagPill(text = actionLabel(rule), container = soft, content = deep)
                TagPill(text = routeKindLabel(rule.kind), container = CreamMuted, content = Mocha)
            }
            RouteSmallIconButton(
                icon = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "上移",
                enabled = !isFirst,
                onClick = onMoveUp,
            )
            Spacer(Modifier.width(5.dp))
            RouteSmallIconButton(
                icon = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "下移",
                enabled = !isLast,
                onClick = onMoveDown,
            )
            Spacer(Modifier.width(5.dp))
            RouteSmallIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "编辑",
                onClick = onEdit,
            )
            Spacer(Modifier.width(5.dp))
            RouteSmallIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "删除",
                tint = RoseDeep,
                background = Rose,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun RouteSmallIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = Mocha,
    background: Color = CreamMuted,
    size: Dp = 28.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) background else background.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else Latte.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// DNS server card & DNS rule card
// ---------------------------------------------------------------------------

@Composable
private fun RouteDnsServerCard(
    server: DnsServer,
    isFinal: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    NovaCard(corner = 22.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PastelIcon(
                icon = Icons.Rounded.Dns,
                tint = MistDeep,
                background = Mist,
                size = 38.dp,
                iconSize = 19.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = server.tag,
                        style = MaterialTheme.typography.titleSmall,
                        color = Espresso,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TagPill(text = RouteDnsTypeLabel(server.type), container = Mist, content = MistDeep)
                    if (isFinal) {
                        TagPill(text = "最终", container = Peach, content = CaramelDeep)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = RouteDnsServerSummary(server),
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            RouteSmallIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "编辑 DNS 服务器",
                onClick = onEdit,
            )
            Spacer(Modifier.width(5.dp))
            RouteSmallIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "删除 DNS 服务器",
                enabled = canDelete,
                tint = RoseDeep,
                background = Rose,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun RouteDnsRuleCard(
    rule: DnsRule,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    NovaCard(corner = 22.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PastelIcon(
                icon = Icons.Rounded.CallSplit,
                tint = LilacDeep,
                background = Lilac,
                size = 38.dp,
                iconSize = 19.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rule.name.ifBlank { routeKindLabel(rule.kind) },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (rule.enabled) Espresso else Latte,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rule.value.ifBlank { "未填写匹配内容" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            NovaSwitch(checked = rule.enabled, onCheckedChange = onToggle)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagPill(text = routeKindLabel(rule.kind), container = CreamMuted, content = Mocha)
                TagPill(text = "→ ${rule.server}", container = Mist, content = MistDeep)
            }
            RouteSmallIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "删除 DNS 规则",
                tint = RoseDeep,
                background = Rose,
                onClick = onDelete,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Rule dialog
// ---------------------------------------------------------------------------

@Composable
private fun RouteRuleDialog(
    initial: RouteRule?,
    onDismiss: () -> Unit,
    onSave: (RouteRule) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var kind by remember { mutableStateOf(initial?.kind ?: "domain_suffix") }
    var value by remember { mutableStateOf(initial?.value.orEmpty()) }
    var action by remember { mutableStateOf(initial?.action ?: "route") }
    var outbound by remember { mutableStateOf(initial?.outbound ?: "proxy") }

    val needsValue = kind != "ip_is_private"
    val canSave = !needsValue || value.isNotBlank()

    NovaDialog(
        title = if (initial == null) "添加路由规则" else "编辑路由规则",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = canSave,
        onConfirm = {
            if (canSave) {
                onSave(
                    RouteRule(
                        id = initial?.id ?: newId(),
                        name = name.trim(),
                        kind = kind,
                        value = if (needsValue) value.trim() else "",
                        action = action,
                        outbound = if (action == "reject") "direct" else outbound,
                        enabled = initial?.enabled ?: true,
                    ),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RouteFieldLabel("规则类型")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RouteKinds.forEach { key ->
                        PillButton(
                            text = routeKindLabel(key),
                            selected = kind == key,
                            onClick = { kind = key },
                            containerColor = CreamMuted,
                        )
                    }
                }
            }

            if (needsValue) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = "匹配内容",
                        placeholder = RouteValuePlaceholder(kind),
                        singleLine = false,
                        minLines = 2,
                    )
                    Text(
                        text = "多个值用英文逗号分隔；每一行也会被视为独立的值。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Latte,
                    )
                    if (value.isBlank()) {
                        RouteErrorText("请填写要匹配的内容")
                    }
                }
            } else {
                Text(
                    text = "私有 IP 无需填写内容，将匹配所有私有与保留地址（如 10.0.0.0/8、192.168.0.0/16、fc00::/7）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RouteFieldLabel("动作")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        text = "路由",
                        selected = action == "route",
                        onClick = { action = "route" },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                    PillButton(
                        text = "拒绝",
                        selected = action == "reject",
                        onClick = { action = "reject" },
                        modifier = Modifier.weight(1f),
                        containerColor = CreamMuted,
                    )
                }
                Text(
                    text = "拒绝会直接中断匹配到的连接，不再转发。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
            }

            if (action == "route") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RouteFieldLabel("出口")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            text = "代理",
                            selected = outbound == "proxy",
                            onClick = { outbound = "proxy" },
                            modifier = Modifier.weight(1f),
                            containerColor = CreamMuted,
                        )
                        PillButton(
                            text = "直连",
                            selected = outbound == "direct",
                            onClick = { outbound = "direct" },
                            modifier = Modifier.weight(1f),
                            containerColor = CreamMuted,
                        )
                    }
                    Text(
                        text = "代理会经过当前节点，直连不经过代理。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Latte,
                    )
                }
            }

            NovaTextField(
                value = name,
                onValueChange = { name = it },
                label = "名称（可选）",
                placeholder = "例如：公司内网直连",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// DNS server dialog
// ---------------------------------------------------------------------------

@Composable
private fun RouteDnsServerDialog(
    initial: DnsServer?,
    existingTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (DnsServer) -> Unit,
) {
    var tag by remember { mutableStateOf(initial?.tag.orEmpty()) }
    var type by remember { mutableStateOf(initial?.type ?: "udp") }
    var server by remember { mutableStateOf(initial?.server.orEmpty()) }
    var portText by remember {
        mutableStateOf(initial?.serverPort?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var path by remember { mutableStateOf(initial?.path.orEmpty()) }
    var tlsName by remember { mutableStateOf(initial?.tlsServerName.orEmpty()) }
    var insecure by remember { mutableStateOf(initial?.insecure ?: false) }
    var detour by remember { mutableStateOf(initial?.detour.orEmpty()) }

    val trimmedTag = tag.trim()
    val needsAddress = type != "local" && type != "fakeip"
    val needsPath = type == "https"
    val needsTls = type == "tls" || type == "https" || type == "quic"

    val tagError = when {
        trimmedTag.isEmpty() -> "请输入标签，例如 dns_google"
        trimmedTag.any { it.isWhitespace() } -> "标签不能包含空格"
        existingTags.any { it != initial?.tag && it == trimmedTag } -> "已存在同名 DNS 服务器"
        else -> null
    }
    val serverError = if (needsAddress && server.isBlank()) "请输入服务器地址" else null
    val portError = if (
        needsAddress && portText.isNotBlank() &&
        (portText.toIntOrNull() == null || portText.toInt() !in 1..65535)
    ) {
        "端口范围 1 – 65535"
    } else {
        null
    }
    val canSave = tagError == null && serverError == null && portError == null

    NovaDialog(
        title = if (initial == null) "添加 DNS 服务器" else "编辑 DNS 服务器",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = canSave,
        onConfirm = {
            if (canSave) {
                onSave(
                    DnsServer(
                        tag = trimmedTag,
                        type = type,
                        server = if (needsAddress) server.trim() else "",
                        serverPort = if (needsAddress) portText.toIntOrNull() ?: 0 else 0,
                        path = if (needsPath) path.trim() else "",
                        detour = if (needsAddress) detour else "",
                        tlsServerName = if (needsTls) tlsName.trim() else "",
                        insecure = needsTls && insecure,
                    ),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NovaTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    label = "标签",
                    placeholder = "例如 dns_google",
                )
                if (tagError != null) RouteErrorText(tagError)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RouteFieldLabel("类型")
                RouteFlowRow {
                    RouteDnsTypes.forEach { (key, label) ->
                        PillButton(
                            text = label,
                            selected = type == key,
                            onClick = { type = key },
                            containerColor = CreamMuted,
                        )
                    }
                }
                Text(
                    text = RouteDnsTypeHint(type),
                    style = MaterialTheme.typography.bodySmall,
                    color = Latte,
                )
            }

            if (needsAddress) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = "服务器地址",
                        placeholder = if (type == "https") "例如 dns.google 或 1.1.1.1" else "例如 8.8.8.8",
                    )
                    if (serverError != null) RouteErrorText(serverError)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTextField(
                        value = portText,
                        onValueChange = { input -> portText = input.filter { it.isDigit() }.take(5) },
                        label = "端口（可选）",
                        placeholder = RouteDnsPortHint(type),
                        keyboardType = KeyboardType.Number,
                    )
                    if (portError != null) RouteErrorText(portError)
                }
            }

            if (needsPath) {
                NovaTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = "路径",
                    placeholder = "/dns-query",
                )
            }

            if (needsTls) {
                NovaTextField(
                    value = tlsName,
                    onValueChange = { tlsName = it },
                    label = "TLS 服务器名称（可选）",
                    placeholder = "例如 dns.google",
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "跳过证书校验",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Espresso,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "仅调试时使用，会降低连接安全性",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    NovaSwitch(checked = insecure, onCheckedChange = { insecure = it })
                }
            }

            if (needsAddress) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RouteFieldLabel("经由出口")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            text = "无",
                            selected = detour.isBlank(),
                            onClick = { detour = "" },
                            modifier = Modifier.weight(1f),
                            containerColor = CreamMuted,
                        )
                        PillButton(
                            text = "代理",
                            selected = detour.isNotBlank(),
                            onClick = { detour = "proxy" },
                            modifier = Modifier.weight(1f),
                            containerColor = CreamMuted,
                        )
                    }
                    Text(
                        text = "选择「代理」后，DNS 查询会经由当前节点发出；选择「无」则直接连接。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Latte,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// DNS rule dialog
// ---------------------------------------------------------------------------

@Composable
private fun RouteDnsRuleDialog(
    servers: List<DnsServer>,
    defaultServer: String,
    onDismiss: () -> Unit,
    onSave: (DnsRule) -> Unit,
) {
    var kind by remember { mutableStateOf("domain_suffix") }
    var value by remember { mutableStateOf("") }
    var server by remember {
        mutableStateOf(
            if (defaultServer.isNotBlank() && servers.any { it.tag == defaultServer }) {
                defaultServer
            } else {
                servers.firstOrNull()?.tag.orEmpty()
            },
        )
    }
    val canSave = value.isNotBlank() && servers.any { it.tag == server }

    NovaDialog(
        title = "添加 DNS 规则",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = canSave,
        onConfirm = {
            if (canSave) {
                onSave(
                    DnsRule(
                        name = "",
                        kind = kind,
                        value = value.trim(),
                        server = server,
                        enabled = true,
                    ),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (servers.isEmpty()) {
                Text(
                    text = "还没有可用的 DNS 服务器，请先关闭本窗口并添加一个 DNS 服务器。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Danger,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RouteFieldLabel("匹配类型")
                    RouteFlowRow {
                        RouteDnsRuleKinds.forEach { key ->
                            PillButton(
                                text = routeKindLabel(key),
                                selected = kind == key,
                                onClick = { kind = key },
                                containerColor = CreamMuted,
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = "域名",
                        placeholder = RouteDnsRulePlaceholder(kind),
                        singleLine = false,
                        minLines = 2,
                    )
                    Text(
                        text = "多个域名用英文逗号分隔。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Latte,
                    )
                    if (value.isBlank()) {
                        RouteErrorText("请填写要匹配的域名")
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RouteFieldLabel("交给 DNS 服务器")
                    RouteFlowRow {
                        servers.forEach { srv ->
                            PillButton(
                                text = srv.tag,
                                selected = server == srv.tag,
                                onClick = { server = srv.tag },
                                containerColor = CreamMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Config preview dialog
// ---------------------------------------------------------------------------

@Composable
private fun RouteConfigPreviewDialog(
    data: NovaData,
    onDismiss: () -> Unit,
) {
    val result = remember(data) { runCatching { ConfigBuilder.build(data) } }
    NovaDialog(title = "sing-box 配置预览", onDismiss = onDismiss) {
        val config = result.getOrNull()
        if (config != null) {
            Text(
                text = "根据当前节点、路由规则与 DNS 设置生成的完整配置：",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CreamBg)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        text = config,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        ),
                        color = Espresso,
                    )
                }
            }
            Text(
                text = "长按文本可选中复制。",
                style = MaterialTheme.typography.bodySmall,
                color = Latte,
            )
        } else {
            val reason = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "未知错误"
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Rose)
                    .padding(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "配置生成失败",
                        style = MaterialTheme.typography.titleSmall,
                        color = RoseDeep,
                    )
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = Espresso,
                    )
                    Text(
                        text = "请检查是否已选择节点，以及路由规则、DNS 设置是否完整。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun RouteFieldLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleSmall, color = Espresso)
}

@Composable
private fun RouteErrorText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = Danger)
}

/**
 * Minimal wrapping row for pill chips (FlowRow is still experimental in this
 * Compose version, so we lay children out ourselves).
 */
@Composable
private fun RouteFlowRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 8.dp,
    verticalSpacing: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val placeables = measurables.map { it.measure(Constraints()) }
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        var x = 0
        var y = 0
        var rowHeight = 0
        var usedWidth = 0
        val positions = ArrayList<IntArray>(placeables.size)
        placeables.forEach { placeable ->
            if (x > 0 && x + placeable.width > maxWidth) {
                x = 0
                y += rowHeight + vGap
                rowHeight = 0
            }
            positions.add(intArrayOf(x, y))
            x += placeable.width + hGap
            rowHeight = maxOf(rowHeight, placeable.height)
            usedWidth = maxOf(usedWidth, x - hGap)
        }
        val totalHeight = if (placeables.isEmpty()) 0 else y + rowHeight
        val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else usedWidth
        layout(width = layoutWidth, height = totalHeight) {
            placeables.forEachIndexed { index, placeable ->
                val position = positions[index]
                placeable.placeRelative(position[0], position[1])
            }
        }
    }
}

private fun RouteDnsTypeLabel(type: String): String = when (type) {
    "local" -> "本地"
    "udp" -> "UDP"
    "tcp" -> "TCP"
    "tls" -> "TLS"
    "https" -> "HTTPS"
    "quic" -> "QUIC"
    "fakeip" -> "FakeIP"
    else -> type.uppercase()
}

private fun RouteDnsServerSummary(server: DnsServer): String = when (server.type) {
    "local" -> "系统本地 DNS"
    "fakeip" -> "FakeIP 地址池"
    else -> buildString {
        append(server.server.ifBlank { "未填写地址" })
        if (server.serverPort > 0) append(":").append(server.serverPort)
        if (server.type == "https" && server.path.isNotBlank()) append(server.path)
        if (server.detour.isNotBlank()) {
            append(" · ")
            append(if (server.detour == "proxy") "经代理" else "经 ${server.detour}")
        }
    }
}

private fun RouteDnsTypeHint(type: String): String = when (type) {
    "local" -> "使用系统当前网络的 DNS，不需要填写地址。"
    "udp" -> "传统 UDP DNS，查询为明文传输。"
    "tcp" -> "TCP DNS，查询为明文传输。"
    "tls" -> "DNS over TLS，查询全程加密。"
    "https" -> "DNS over HTTPS，使用 HTTPS 加密查询。"
    "quic" -> "DNS over QUIC，加密且握手更快。"
    "fakeip" -> "为域名分配 FakeIP，由代理节点解析真实地址。"
    else -> ""
}

private fun RouteDnsPortHint(type: String): String = when (type) {
    "udp", "tcp" -> "默认 53"
    "tls", "quic" -> "默认 853"
    "https" -> "默认 443"
    else -> "可选"
}

private fun RouteValuePlaceholder(kind: String): String = when (kind) {
    "domain_suffix" -> "example.com, google.com"
    "domain_keyword" -> "google, youtube"
    "domain" -> "www.example.com"
    "domain_regex" -> "^ads?\\..*"
    "ip_cidr" -> "10.0.0.0/8, 192.168.0.0/16"
    "port" -> "443, 8443"
    "port_range" -> "1000:2000"
    "package_name" -> "com.example.app"
    "package_name_regex" -> "^com\\.tencent\\..*"
    "process_name" -> "curl"
    "protocol" -> "bittorrent, quic"
    "network" -> "tcp, udp"
    "rule_set" -> "geosite-cn"
    else -> "请输入匹配内容"
}

private fun RouteDnsRulePlaceholder(kind: String): String = when (kind) {
    "domain_suffix" -> "example.com, google.com"
    "domain_keyword" -> "google, ads"
    "domain" -> "www.example.com"
    "domain_regex" -> "^ads?\\..*"
    else -> "请输入域名"
}
