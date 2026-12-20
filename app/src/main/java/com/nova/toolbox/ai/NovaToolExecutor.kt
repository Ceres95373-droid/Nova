package com.nova.toolbox.ai

import androidx.compose.ui.graphics.luminance
import com.nova.toolbox.data.AppearanceSettings
import com.nova.toolbox.data.DnsRule
import com.nova.toolbox.data.DnsServer
import com.nova.toolbox.data.DnsSettings
import com.nova.toolbox.data.NovaRepository
import com.nova.toolbox.data.NovaFeature
import com.nova.toolbox.data.FeatureStep
import com.nova.toolbox.data.NovaPlugin
import com.nova.toolbox.data.Profile
import com.nova.toolbox.data.PageStyle
import com.nova.toolbox.data.RouteRule
import com.nova.toolbox.data.actionLabel
import com.nova.toolbox.data.activeProvider
import com.nova.toolbox.data.bytesLabel
import com.nova.toolbox.data.modeLabel
import com.nova.toolbox.data.newId
import com.nova.toolbox.data.defaultRouteRules
import com.nova.toolbox.data.protocolLabel
import com.nova.toolbox.data.routeKindLabel
import com.nova.toolbox.data.speedLabel
import com.nova.toolbox.engine.ConfigBuilder
import com.nova.toolbox.engine.EngineController
import com.nova.toolbox.engine.EngineStatus
import com.nova.toolbox.net.ShareLinkParser
import com.nova.toolbox.ui.theme.BuiltinBackgrounds
import com.nova.toolbox.ui.theme.NovaPageIds
import com.nova.toolbox.ui.theme.NovaPaletteIds
import com.nova.toolbox.ui.theme.NovaPaletteSeeds
import com.nova.toolbox.ui.theme.colorToHex
import com.nova.toolbox.ui.theme.densityLabel
import com.nova.toolbox.ui.theme.pageLabel
import com.nova.toolbox.ui.theme.parseHexColor
import io.nekohasekai.libbox.Libbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * A tool the LLM may call. [parameters] is a JSON Schema object describing the
 * arguments; it is sent verbatim to OpenAI/Anthropic and converted to the Gemini
 * OpenAPI subset for Gemini.
 */
data class NovaTool(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

// ------------------------------------------------------------------ constants

private const val AI_RELOAD_HINT = "如 VPN 正在运行，Nova 会自动热重载，无需重复调用 reload_engine。"
private const val AI_SNAPSHOT_PREFIX = "AI: "

private val AI_ROUTE_KINDS = listOf(
    "domain_suffix", "domain_keyword", "domain", "domain_regex",
    "ip_cidr", "ip_is_private", "port", "port_range",
    "package_name", "package_name_regex", "process_name",
    "protocol", "network", "rule_set",
)
private val AI_ROUTE_ACTIONS = listOf("route", "reject")
private val AI_OUTBOUNDS = listOf("proxy", "direct")
private val AI_MODES = listOf("rule", "global", "direct")
private val AI_DNS_TYPES = listOf("local", "udp", "tcp", "tls", "https", "quic", "fakeip")
private val AI_DNS_RULE_KINDS = listOf("domain_suffix", "domain_keyword", "domain", "domain_regex")
private val AI_DNS_STRATEGIES = listOf("prefer_ipv4", "prefer_ipv6", "ipv4_only", "ipv6_only")
private val AI_LOG_LEVELS = listOf("debug", "info", "warn", "error")
private val AI_PER_APP_MODES = listOf("off", "include", "exclude")
private val AI_ROUTE_PROTOCOLS = setOf("tls", "http", "quic", "dns", "stun", "bittorrent", "dtls", "ssh", "rdp", "ntp")
private val AI_ROUTE_NETWORKS = setOf("tcp", "udp", "icmp")
private val AI_PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
private val AI_THEME_MODES = listOf("system", "light", "dark")
private val AI_DENSITIES = listOf("compact", "cozy", "spacious")
private val AI_BG_STYLES = listOf("none", "aurora", "sunset", "mint", "night", "paper", "grid")
private val AI_PALETTE_IDS = NovaPaletteIds + "custom"
private val CREATIVE_TOOL_NAMES = setOf("create_feature", "update_feature", "delete_feature", "list_features", "run_feature")
private val PLUGIN_TOOL_NAMES = setOf("create_plugin", "update_plugin", "delete_plugin", "list_plugins", "set_plugin_enabled")
private val ALL_CREATIVE_TOOL_NAMES = CREATIVE_TOOL_NAMES + PLUGIN_TOOL_NAMES

/**
 * Executes Nova's AI tools against [repo] and [engine].
 *
 * All mutating tools persist through `repo.update(label = "AI: <toolName>") { ... }`
 * so every AI change creates a rollback snapshot and a failed validation never
 * touches state. Tool results never contain profile credentials (outboundJson,
 * share links, UUIDs, passwords) or API keys.
 */
class NovaToolExecutor(private val repo: NovaRepository, private val engine: EngineController) {

    val tools: List<NovaTool> = buildTools()
    val creativeTools: List<NovaTool> = buildCreativeTools()
    val pluginTools: List<NovaTool> = buildPluginTools()

    /** Standard mode exposes the original 35 tools; creative mode adds feature + plugin authoring tools. */
    fun toolsForMode(mode: String): List<NovaTool> = if (mode == "creative") tools + creativeTools + pluginTools else tools

    /** Compact live state summary injected into the system prompt on each model call. */
    internal fun currentStateSummary(): String = aiStateSummary(repo, engine, tools.map { it.name })

    /**
     * Runs tool [name] with raw JSON [argumentsJson]. Never throws for bad arguments
     * or failing tools: every problem is returned as a `"错误：..."` string. Coroutine
     * cancellation is the only exception that propagates.
     */
    suspend fun execute(name: String, argumentsJson: String): String = withContext(Dispatchers.IO) {
        val parsed = try {
            aiParseArguments(argumentsJson)
        } catch (e: ToolArgumentException) {
            return@withContext "错误：${e.message}"
        }
        try {
            if (name in ALL_CREATIVE_TOOL_NAMES) return@withContext runCreativeTool(name, parsed)
            runTool(name, ToolArgs(parsed))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ToolArgumentException) {
            "错误：${e.message}"
        } catch (e: Throwable) {
            "错误：工具 $name 执行失败：${aiTruncate(e.message ?: e.javaClass.simpleName, 300)}"
        }
    }

    // ================================================================== dispatch

    private fun runTool(name: String, args: ToolArgs): String = when (name) {
        "get_state" -> getState()
        "list_profiles" -> listProfiles()
        "get_routing" -> getRouting()
        "add_route_rule" -> addRouteRule(args)
        "update_route_rule" -> updateRouteRule(args)
        "remove_route_rule" -> removeRouteRule(args)
        "clear_route_rules" -> clearRouteRules()
        "move_route_rule" -> moveRouteRule(args)
        "set_routing_mode" -> setRoutingMode(args)
        "set_final_outbound" -> setFinalOutbound(args)
        "get_dns" -> getDns()
        "add_dns_server" -> addDnsServer(args)
        "remove_dns_server" -> removeDnsServer(args)
        "add_dns_rule" -> addDnsRule(args)
        "remove_dns_rule" -> removeDnsRule(args)
        "update_dns_settings" -> updateDnsSettings(args)
        "update_settings" -> updateAppSettings(args)
        "select_profile" -> selectProfile(args)
        "import_profile" -> importProfile(args)
        "get_engine_logs" -> getEngineLogs(args)
        "reload_engine" -> reloadEngine()
        "start_vpn" -> startVpn()
        "stop_vpn" -> stopVpn()
        "validate_config" -> validateConfig()
        "undo_last_ai_change" -> undoLastAiChange()
        "undo_all_ai_changes" -> undoAllAiChanges()
        "reset_network_settings" -> resetNetworkSettings()
        "test_connection" -> testConnection(args)
        "get_appearance" -> getAppearance()
        "set_theme_mode" -> setThemeMode(args)
        "set_color_palette" -> setColorPalette(args)
        "update_page_style" -> updatePageStyle(args)
        "update_page_layout" -> updatePageLayout(args)
        "reset_appearance" -> resetAppearance(args)
        "set_brand_name" -> setBrandName(args)
        else -> throw ToolArgumentException("未知工具「$name」。可用工具：${tools.joinToString(", ") { it.name }}")
    }

    // ================================================================= read tools

    private fun getState(): String {
        val data = repo.data.value
        val s = data.settings
        val st = engine.state.value
        val active = data.profiles.firstOrNull { it.id == s.activeProfileId }
        val provider = data.ai.activeProvider()
        val now = System.currentTimeMillis()
        val uptime = if (st.isActive && st.startedAt > 0) (now - st.startedAt).coerceAtLeast(0) / 1000 else 0
        return buildJsonObject {
            put(
                "vpn",
                buildJsonObject {
                    put("status", st.status.name)
                    put("statusLabel", aiEngineStatusLabel(st.status))
                    put("running", st.isRunning)
                    if (st.profileName.isNotBlank()) put("profileName", st.profileName)
                    st.error?.takeIf { it.isNotBlank() }?.let { put("error", aiTruncate(it, 400)) }
                    put("uptimeSeconds", uptime)
                    put("uplink", speedLabel(st.uplink))
                    put("downlink", speedLabel(st.downlink))
                    put("uplinkTotal", bytesLabel(st.uplinkTotal))
                    put("downlinkTotal", bytesLabel(st.downlinkTotal))
                    put("connectionsIn", st.connectionsIn)
                    put("connectionsOut", st.connectionsOut)
                },
            )
            put("activeProfile", active?.let { profileJson(it, active = true) } ?: JsonNull)
            put("profileCount", data.profiles.size)
            put(
                "settings",
                buildJsonObject {
                    put("mode", s.mode)
                    put("modeLabel", modeLabel(s.mode))
                    put("finalOutbound", s.finalOutbound)
                    put("ruleCount", s.rules.size)
                    put("enabledRuleCount", s.rules.count { it.enabled })
                    put("ipv6", s.ipv6)
                    put("allowBypass", s.allowBypass)
                    put("sniff", s.sniff)
                    put("strictRoute", s.strictRoute)
                    put("mtu", s.mtu)
                    put("logLevel", s.logLevel)
                    put("perAppMode", s.perAppMode)
                    put("perAppPackages", buildJsonArray { s.perAppPackages.forEach { add(JsonPrimitive(it)) } })
                },
            )
            put(
                "dns",
                buildJsonObject {
                    put("final", s.dns.final)
                    put("strategy", s.dns.strategy)
                    put("disableCache", s.dns.disableCache)
                    put("independentCache", s.dns.independentCache)
                    put("serverCount", s.dns.servers.size)
                    put("servers", buildJsonArray { s.dns.servers.forEach { add(dnsServerJson(it)) } })
                    put("ruleCount", s.dns.rules.size)
                },
            )
            put("undoSnapshots", repo.snapshots.value.size)
            put(
                "aiProvider",
                if (provider == null) {
                    JsonNull
                } else {
                    buildJsonObject {
                        put("name", provider.name)
                        put("kind", provider.kind)
                        put("model", provider.model.ifBlank { "（未设置）" })
                        put("apiKeyConfigured", provider.apiKey.isNotBlank())
                        put(
                            "ready",
                            provider.apiKey.isNotBlank() && provider.model.isNotBlank() && provider.baseUrl.isNotBlank(),
                        )
                    }
                },
            )
            put("toolCount", tools.size)
        }.toString()
    }

    private fun listProfiles(): String {
        val data = repo.data.value
        val activeId = data.settings.activeProfileId
        val active = data.profiles.firstOrNull { it.id == activeId }
        return buildJsonObject {
            put("count", data.profiles.size)
            put("activeProfileId", active?.id?.let { JsonPrimitive(it) } ?: JsonNull)
            put("activeProfileName", active?.name?.let { JsonPrimitive(it) } ?: JsonNull)
            put("profiles", buildJsonArray { data.profiles.forEach { add(profileJson(it, active = it.id == activeId)) } })
            if (active == null) {
                put(
                    "note",
                    if (data.profiles.isEmpty()) "尚未导入任何节点，可用 import_profile 导入分享链接。"
                    else "当前没有选中节点，可用 select_profile 选择一个。",
                )
            }
        }.toString()
    }

    private fun getRouting(): String {
        val s = repo.data.value.settings
        return buildJsonObject {
            put("mode", s.mode)
            put("modeLabel", modeLabel(s.mode))
            put("finalOutbound", s.finalOutbound)
            put("ruleCount", s.rules.size)
            put("enabledRuleCount", s.rules.count { it.enabled })
            put("rules", buildJsonArray { s.rules.forEachIndexed { index, rule -> add(routeRuleJson(rule, index)) } })
        }.toString()
    }

    private fun getDns(): String {
        val dns = repo.data.value.settings.dns
        return buildJsonObject {
            put("final", dns.final)
            put("strategy", dns.strategy)
            put("disableCache", dns.disableCache)
            put("independentCache", dns.independentCache)
            put("serverCount", dns.servers.size)
            put("servers", buildJsonArray { dns.servers.forEach { add(dnsServerJson(it)) } })
            put("ruleCount", dns.rules.size)
            put("rules", buildJsonArray { dns.rules.forEachIndexed { index, rule -> add(dnsRuleJson(rule, index)) } })
        }.toString()
    }

    // ============================================================== route rules

    private fun addRouteRule(args: ToolArgs): String {
        val kind = args.string("kind")?.trim()?.lowercase()
        if (kind.isNullOrEmpty()) throw ToolArgumentException("缺少必填参数 kind（规则类型，如 domain_suffix）")
        if (kind !in AI_ROUTE_KINDS) {
            throw ToolArgumentException("kind 不支持「$kind」；可选值：${AI_ROUTE_KINDS.joinToString("、")}")
        }
        val action = args.string("action")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "route"
        if (action !in AI_ROUTE_ACTIONS) {
            throw ToolArgumentException("action 只能是 route（路由）或 reject（拒绝），收到：$action")
        }
        val outboundRaw = args.string("outbound")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "proxy"
        if (outboundRaw !in AI_OUTBOUNDS) {
            throw ToolArgumentException("outbound 只能是 proxy（走代理）或 direct（直连），收到：$outboundRaw")
        }
        val enabled = args.boolean("enabled") ?: true
        val value = if (kind == "ip_is_private") "" else args.string("value")?.trim().orEmpty()
        aiValidateRouteValue(kind, value)
        val rule = RouteRule(
            id = newId(),
            name = args.string("name")?.trim().orEmpty(),
            kind = kind,
            value = value,
            action = action,
            outbound = if (action == "reject") "direct" else outboundRaw,
            enabled = enabled,
        )
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "add_route_rule") { data ->
            data.copy(settings = data.settings.copy(rules = data.settings.rules + rule))
        }
        val position = after.settings.rules.indexOfFirst { it.id == rule.id } + 1
        return "已新增路由规则（第 $position 条，共 ${after.settings.rules.size} 条）：${routeRuleJson(rule)}。$AI_RELOAD_HINT"
    }

    private fun updateRouteRule(args: ToolArgs): String {
        val idArg = args.string("id")?.trim().orEmpty()
        val nameArg = args.string("name")?.trim().orEmpty()
        if (idArg.isEmpty() && nameArg.isEmpty()) {
            throw ToolArgumentException("必须提供要修改规则的 id 或 name（可用 get_routing 查看规则）")
        }
        val newName = args.string("newName")
        val kindArg = args.string("kind")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (kindArg != null && kindArg !in AI_ROUTE_KINDS) {
            throw ToolArgumentException("kind 不支持「$kindArg」；可选值：${AI_ROUTE_KINDS.joinToString("、")}")
        }
        val valueArg = args.string("value")?.trim()
        val outboundArg = args.string("outbound")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (outboundArg != null && outboundArg !in AI_OUTBOUNDS) {
            throw ToolArgumentException("outbound 只能是 proxy（走代理）或 direct（直连），收到：$outboundArg")
        }
        val actionArg = args.string("action")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (actionArg != null && actionArg !in AI_ROUTE_ACTIONS) {
            throw ToolArgumentException("action 只能是 route（路由）或 reject（拒绝），收到：$actionArg")
        }
        val enabledArg = args.boolean("enabled")
        if (newName == null && kindArg == null && valueArg == null && outboundArg == null && actionArg == null && enabledArg == null) {
            throw ToolArgumentException("没有提供任何要修改的字段（newName、kind、value、outbound、action、enabled 至少提供一个）")
        }
        var updated: RouteRule? = null
        repo.update(label = AI_SNAPSHOT_PREFIX + "update_route_rule") { data ->
            val rules = data.settings.rules
            val target = resolveRule(rules, idArg.ifEmpty { null }, nameArg.ifEmpty { null })
            val kind = kindArg ?: target.kind
            val action = actionArg ?: target.action
            val value = when {
                kind == "ip_is_private" -> ""
                valueArg != null -> valueArg
                target.kind == "ip_is_private" && target.value.isBlank() -> ""
                else -> target.value
            }
            aiValidateRouteValue(kind, value)
            val candidate = target.copy(
                name = if (newName != null) newName.trim() else target.name,
                kind = kind,
                value = value,
                action = action,
                outbound = if (action == "reject") "direct" else (outboundArg ?: target.outbound),
                enabled = enabledArg ?: target.enabled,
            )
            if (candidate == target) return@update data
            updated = candidate
            data.copy(settings = data.settings.copy(rules = rules.map { if (it.id == target.id) candidate else it }))
        }
        val rule = updated ?: return "路由规则没有变化（传入的值与原规则相同）。"
        return "已更新路由规则：${routeRuleJson(rule)}。$AI_RELOAD_HINT"
    }

    private fun removeRouteRule(args: ToolArgs): String {
        val idArg = args.string("id")?.trim().orEmpty()
        val nameArg = args.string("name")?.trim().orEmpty()
        if (idArg.isEmpty() && nameArg.isEmpty()) {
            throw ToolArgumentException("必须提供要删除规则的 id 或 name（可用 get_routing 查看规则）")
        }
        var removed: RouteRule? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "remove_route_rule") { data ->
            val target = resolveRule(data.settings.rules, idArg.ifEmpty { null }, nameArg.ifEmpty { null })
            removed = target
            data.copy(settings = data.settings.copy(rules = data.settings.rules.filterNot { it.id == target.id }))
        }
        val rule = removed ?: throw ToolArgumentException("找不到要删除的路由规则")
        return "已删除路由规则：${routeRuleJson(rule)}。当前剩余 ${after.settings.rules.size} 条路由规则。$AI_RELOAD_HINT"
    }

    private fun clearRouteRules(): String {
        if (repo.data.value.settings.rules.isEmpty()) return "当前没有路由规则，无需清空。"
        var removedCount = 0
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "clear_route_rules") { data ->
            removedCount = data.settings.rules.size
            data.copy(settings = data.settings.copy(rules = emptyList()))
        }
        return "已清空全部路由规则（共删除 $removedCount 条），当前规则数为 ${after.settings.rules.size}。$AI_RELOAD_HINT"
    }

    private fun moveRouteRule(args: ToolArgs): String {
        val key = args.string("id")?.trim().orEmpty()
        if (key.isEmpty()) throw ToolArgumentException("缺少必填参数 id（规则 id 或规则名称）")
        val direction = args.string("direction")?.trim()?.lowercase().orEmpty()
        if (direction != "up" && direction != "down") {
            throw ToolArgumentException("direction 只能是 up（上移）或 down（下移），收到：${args.string("direction").orEmpty()}")
        }
        var note: String? = null
        var movedName = ""
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "move_route_rule") { data ->
            val rules = data.settings.rules
            val target = findRuleByKeyOrThrow(rules, key)
            val index = rules.indexOfFirst { it.id == target.id }
            val to = if (direction == "up") index - 1 else index + 1
            if (to < 0) {
                note = "规则「${displayRuleName(target)}」已经在最前面，未移动。"
                return@update data
            }
            if (to >= rules.size) {
                note = "规则「${displayRuleName(target)}」已经在最后面，未移动。"
                return@update data
            }
            val list = rules.toMutableList()
            list.removeAt(index)
            list.add(to, target)
            movedName = displayRuleName(target)
            data.copy(settings = data.settings.copy(rules = list))
        }
        note?.let { return it }
        val order = after.settings.rules.mapIndexed { index, rule -> "${index + 1}. ${displayRuleName(rule)}" }.joinToString("；")
        return "已将规则「$movedName」${if (direction == "up") "上移" else "下移"}一位。当前规则顺序：$order。$AI_RELOAD_HINT"
    }

    private fun setRoutingMode(args: ToolArgs): String {
        val mode = args.string("mode")?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少必填参数 mode（rule / global / direct）")
        if (mode !in AI_MODES) {
            throw ToolArgumentException("mode 只能是 rule（规则分流）、global（全局代理）或 direct（全局直连），收到：$mode")
        }
        val finalArg = args.string("finalOutbound")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (finalArg != null && finalArg !in AI_OUTBOUNDS) {
            throw ToolArgumentException("finalOutbound 只能是 proxy（代理）或 direct（直连），收到：$finalArg")
        }
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "set_routing_mode") { data ->
            data.copy(settings = data.settings.copy(mode = mode, finalOutbound = finalArg ?: data.settings.finalOutbound))
        }
        val s = after.settings
        val extra = if (finalArg != null) "，并把 rule 模式的最终出站设为${aiOutboundText(finalArg)}" else ""
        return "已将路由模式设为「${modeLabel(s.mode)}」（mode=${s.mode}）$extra。当前最终出站：${aiOutboundText(s.finalOutbound)}。$AI_RELOAD_HINT"
    }

    private fun setFinalOutbound(args: ToolArgs): String {
        val outbound = args.string("outbound")?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少必填参数 outbound（proxy 或 direct）")
        if (outbound !in AI_OUTBOUNDS) {
            throw ToolArgumentException("outbound 只能是 proxy（走代理）或 direct（直连），收到：$outbound")
        }
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "set_final_outbound") { data ->
            data.copy(settings = data.settings.copy(finalOutbound = outbound))
        }
        val s = after.settings
        return "已将规则模式（rule）下未命中规则的流量设为${aiOutboundText(s.finalOutbound)}，当前路由模式为「${modeLabel(s.mode)}」。$AI_RELOAD_HINT"
    }

    // ======================================================================= DNS

    private fun addDnsServer(args: ToolArgs): String {
        val tag = args.string("tag")?.trim().orEmpty()
        if (tag.isEmpty()) throw ToolArgumentException("缺少必填参数 tag（DNS 服务器的唯一标识）")
        if (tag.any { it.isWhitespace() || it == ',' || it == '，' }) {
            throw ToolArgumentException("tag 不能包含空格或逗号：$tag")
        }
        if (tag.length > 48) throw ToolArgumentException("tag 过长（最多 48 个字符）")
        val rawType = args.string("type")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: throw ToolArgumentException("缺少必填参数 type（local / udp / tcp / tls / https / quic / fakeip）")
        val type = when (rawType) {
            "local", "fakeip", "udp", "tcp", "tls", "quic", "https" -> rawType
            "doh", "http", "h3", "http3" -> "https"
            "dot" -> "tls"
            "doq" -> "quic"
            else -> throw ToolArgumentException("type 不支持「$rawType」；可选值：${AI_DNS_TYPES.joinToString("、")}")
        }
        val needsAddress = type != "local" && type != "fakeip"
        var server = ""
        var serverPort = 0
        var path = ""
        var tlsServerName = ""
        var insecure = false
        var detour = ""
        var domainResolver = ""
        if (needsAddress) {
            server = args.string("server")?.trim().orEmpty()
            if (server.isEmpty()) {
                throw ToolArgumentException("type=$type 的 DNS 服务器必须提供 server（主机名或 IP，例如 1.1.1.1 或 dns.google）")
            }
            if (server.any { it.isWhitespace() }) throw ToolArgumentException("server 不能包含空白字符：$server")
            if (server.contains("://") || server.contains('/')) {
                throw ToolArgumentException("server 只填写主机名或 IP，不要包含协议或路径：$server")
            }
            val portArg = args.int("serverPort")
            if (portArg != null) {
                if (portArg !in 1..65535) throw ToolArgumentException("serverPort 必须在 1 到 65535 之间，收到：$portArg")
                serverPort = portArg
            }
            tlsServerName = args.string("tlsServerName")?.trim().orEmpty()
            if (tlsServerName.any { it.isWhitespace() }) throw ToolArgumentException("tlsServerName 不能包含空白字符：$tlsServerName")
            insecure = args.boolean("insecure") ?: false
            if (type == "https") {
                path = args.string("path")?.trim().orEmpty()
                if (path.isNotEmpty() && !path.startsWith("/")) path = "/$path"
            }
            val rawDetour = args.string("detour")?.trim()?.lowercase().orEmpty()
            if (rawDetour.isNotEmpty() && rawDetour != "none" && rawDetour != "off" && rawDetour != "无") {
          if (rawDetour !in AI_OUTBOUNDS) {
            throw ToolArgumentException("detour 只能为 proxy、direct 或留空，收到：$rawDetour")
          }
          // Never store detour=direct: sing-box rejects DNS transports pointing at the empty
          // built-in direct outbound. Omitting detour is the supported way to dial directly.
          detour = if (rawDetour == "proxy") rawDetour else ""
            }
            domainResolver = args.string("domainResolver")?.trim().orEmpty()
            if (domainResolver.any { it.isWhitespace() }) {
                throw ToolArgumentException("domainResolver 应为 DNS 服务器的 tag，不能包含空白字符")
            }
        }
        val newServer = DnsServer(
            tag = tag,
            type = type,
            server = server,
            serverPort = serverPort,
            path = path,
            detour = detour,
            domainResolver = domainResolver,
            tlsServerName = tlsServerName,
            insecure = insecure,
        )
        var error: String? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "add_dns_server") { data ->
            val dns = data.settings.dns
            if (dns.servers.any { it.tag == tag }) {
                error = "已存在 tag 为「$tag」的 DNS 服务器，请换一个 tag，或先用 remove_dns_server 删除旧的"
                return@update data
            }
            if (domainResolver.isNotEmpty() && domainResolver != tag && dns.servers.none { it.tag == domainResolver }) {
                error = "domainResolver 引用的 DNS 服务器「$domainResolver」不存在；现有服务器：${dns.servers.joinToString("、") { it.tag }.ifBlank { "无" }}"
                return@update data
            }
            data.copy(settings = data.settings.copy(dns = dns.copy(servers = dns.servers + newServer)))
        }
        error?.let { throw ToolArgumentException(it) }
        val dns = after.settings.dns
        return "已新增 DNS 服务器：${dnsServerJson(newServer)}。当前共 ${dns.servers.size} 台 DNS 服务器，默认服务器（final）为「${dns.final}」；如需把新服务器设为默认，请调用 update_dns_settings。$AI_RELOAD_HINT"
    }

    private fun removeDnsServer(args: ToolArgs): String {
        val tag = args.string("tag")?.trim().orEmpty()
        if (tag.isEmpty()) throw ToolArgumentException("缺少必填参数 tag（要删除的 DNS 服务器标识）")
        var removed: DnsServer? = null
        var removedRules = 0
        var finalMoved = false
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "remove_dns_server") { data ->
            val dns = data.settings.dns
            val target = dns.servers.firstOrNull { it.tag == tag }
                ?: throw ToolArgumentException("找不到 tag 为「$tag」的 DNS 服务器；现有服务器：${dns.servers.joinToString("、") { it.tag }.ifBlank { "无" }}")
            if (dns.servers.size <= 1) {
                throw ToolArgumentException("不能删除最后一台 DNS 服务器「$tag」，至少需要保留一台")
            }
            val remaining = dns.servers.filterNot { it.tag == tag }
            val newFinal = if (dns.final == tag) remaining.first().tag else dns.final
            val remainingRules = dns.rules.filterNot { it.server == tag }
            removed = target
            removedRules = dns.rules.size - remainingRules.size
            finalMoved = dns.final == tag
            data.copy(settings = data.settings.copy(dns = dns.copy(servers = remaining, final = newFinal, rules = remainingRules)))
        }
        val server = removed ?: throw ToolArgumentException("找不到要删除的 DNS 服务器")
        val sb = StringBuilder("已删除 DNS 服务器：${dnsServerJson(server)}。")
        if (finalMoved) sb.append("它原是默认服务器（final），final 已自动切换为「${after.settings.dns.final}」。")
        if (removedRules > 0) sb.append("同时移除了 $removedRules 条引用它的 DNS 规则。")
        sb.append("当前剩余 ${after.settings.dns.servers.size} 台 DNS 服务器。$AI_RELOAD_HINT")
        return sb.toString()
    }

    private fun addDnsRule(args: ToolArgs): String {
        val kind = args.string("kind")?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少必填参数 kind（domain_suffix / domain_keyword / domain / domain_regex）")
        if (kind !in AI_DNS_RULE_KINDS) {
            throw ToolArgumentException("kind 不支持「$kind」；可选值：${AI_DNS_RULE_KINDS.joinToString("、")}")
        }
        val value = args.string("value")?.trim().orEmpty()
        if (value.isEmpty()) throw ToolArgumentException("缺少必填参数 value（要匹配的域名或关键词，多个值用英文逗号分隔）")
        if (kind == "domain_regex") {
            for (item in aiSplitValues(value)) aiValidateRegex(item)
        }
        val server = args.string("server")?.trim().orEmpty()
        if (server.isEmpty()) throw ToolArgumentException("缺少必填参数 server（已存在的 DNS 服务器 tag，可用 get_dns 查看）")
        val rule = DnsRule(
            id = newId(),
            name = args.string("name")?.trim().orEmpty(),
            kind = kind,
            value = value,
            server = server,
            enabled = true,
        )
        var error: String? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "add_dns_rule") { data ->
            val dns = data.settings.dns
            if (dns.servers.none { it.tag == server }) {
                error = "server 指定的 DNS 服务器「$server」不存在；请先用 add_dns_server 添加，或改用现有服务器：${dns.servers.joinToString("、") { it.tag }.ifBlank { "无" }}"
                return@update data
            }
            data.copy(settings = data.settings.copy(dns = dns.copy(rules = dns.rules + rule)))
        }
        error?.let { throw ToolArgumentException(it) }
        return "已新增 DNS 规则（第 ${after.settings.dns.rules.size} 条，共 ${after.settings.dns.rules.size} 条）：${dnsRuleJson(rule)}。$AI_RELOAD_HINT"
    }

    private fun removeDnsRule(args: ToolArgs): String {
        val key = args.string("id")?.trim().orEmpty()
        if (key.isEmpty()) throw ToolArgumentException("缺少必填参数 id（DNS 规则 id 或规则名称，可用 get_dns 查看）")
        var removed: DnsRule? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "remove_dns_rule") { data ->
            val dns = data.settings.dns
            val target = resolveDnsRule(dns.rules, key)
            removed = target
            data.copy(settings = data.settings.copy(dns = dns.copy(rules = dns.rules.filterNot { it.id == target.id })))
        }
        val rule = removed ?: throw ToolArgumentException("找不到要删除的 DNS 规则")
        return "已删除 DNS 规则：${dnsRuleJson(rule)}。当前剩余 ${after.settings.dns.rules.size} 条 DNS 规则。$AI_RELOAD_HINT"
    }

    private fun updateDnsSettings(args: ToolArgs): String {
        val finalArg = args.string("final")?.trim()
        val strategyArg = args.string("strategy")?.trim()?.lowercase()
        val disableCache = args.boolean("disableCache")
        val independentCache = args.boolean("independentCache")
        if (finalArg == null && strategyArg == null && disableCache == null && independentCache == null) {
            throw ToolArgumentException("请至少提供一个要修改的字段（final、strategy、disableCache、independentCache）")
        }
        if (finalArg != null && finalArg.isEmpty()) {
            throw ToolArgumentException("final 不能为空，请填写已存在的 DNS 服务器 tag")
        }
        if (strategyArg != null && strategyArg !in AI_DNS_STRATEGIES) {
            throw ToolArgumentException("strategy 只能是 prefer_ipv4、prefer_ipv6、ipv4_only 或 ipv6_only，收到：$strategyArg")
        }
        var error: String? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "update_dns_settings") { data ->
            val dns = data.settings.dns
            if (finalArg != null && dns.servers.none { it.tag == finalArg }) {
                error = "final 指定的 DNS 服务器「$finalArg」不存在；现有服务器：${dns.servers.joinToString("、") { it.tag }.ifBlank { "无" }}"
                return@update data
            }
            data.copy(
                settings = data.settings.copy(
                    dns = dns.copy(
                        final = finalArg ?: dns.final,
                        strategy = strategyArg ?: dns.strategy,
                        disableCache = disableCache ?: dns.disableCache,
                        independentCache = independentCache ?: dns.independentCache,
                    ),
                ),
            )
        }
        error?.let { throw ToolArgumentException(it) }
        val dns = after.settings.dns
        val changes = ArrayList<String>()
        if (finalArg != null) changes.add("final=$finalArg")
        if (strategyArg != null) changes.add("strategy=$strategyArg")
        if (disableCache != null) changes.add("disableCache=$disableCache")
        if (independentCache != null) changes.add("independentCache=$independentCache")
        return "已更新 DNS 设置：${changes.joinToString("，")}。当前：final=${dns.final}，strategy=${dns.strategy}，disableCache=${dns.disableCache}，independentCache=${dns.independentCache}。$AI_RELOAD_HINT"
    }

    // ================================================================== settings

    private fun updateAppSettings(args: ToolArgs): String {
        val ipv6 = args.boolean("ipv6")
        val allowBypass = args.boolean("allowBypass")
        val sniff = args.boolean("sniff")
        val strictRoute = args.boolean("strictRoute")
        val mtuArg = args.int("mtu")
        if (mtuArg != null && mtuArg !in 1280..65535) {
            throw ToolArgumentException("mtu 必须在 1280 到 65535 之间，收到：$mtuArg")
        }
        val logLevelArg = args.string("logLevel")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (logLevelArg != null && logLevelArg !in AI_LOG_LEVELS) {
            throw ToolArgumentException("logLevel 只能是 debug、info、warn、error，收到：$logLevelArg")
        }
        val perAppModeArg = args.string("perAppMode")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (perAppModeArg != null && perAppModeArg !in AI_PER_APP_MODES) {
            throw ToolArgumentException("perAppMode 只能是 off（关闭）、include（仅所选应用走 VPN）或 exclude（所选应用不走 VPN），收到：$perAppModeArg")
        }
        val perAppPackagesArg = args.stringList("perAppPackages")?.let { list ->
            list.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        if (perAppPackagesArg != null) {
            val invalid = perAppPackagesArg.filterNot { AI_PACKAGE_NAME_REGEX.matches(it) }
            if (invalid.isNotEmpty()) {
                throw ToolArgumentException("perAppPackages 包含无效的 Android 包名：${invalid.take(3).joinToString("、")}（格式应类似 com.example.app）")
            }
        }
        if (ipv6 == null && allowBypass == null && sniff == null && strictRoute == null && mtuArg == null &&
            logLevelArg == null && perAppModeArg == null && perAppPackagesArg == null
        ) {
            throw ToolArgumentException("请至少提供一个要修改的设置项（ipv6、allowBypass、sniff、strictRoute、mtu、logLevel、perAppMode、perAppPackages）")
        }
        var error: String? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "update_settings") { data ->
            val s = data.settings
            val nextMode = perAppModeArg ?: s.perAppMode
            val nextPackages = perAppPackagesArg ?: s.perAppPackages
            if (nextMode != "off" && nextPackages.isEmpty()) {
                error = "启用按应用分流（perAppMode=$nextMode）时 perAppPackages 不能为空；请同时提供要包含/排除的应用包名，或先把 perAppMode 设为 off"
                return@update data
            }
            data.copy(
                settings = s.copy(
                    ipv6 = ipv6 ?: s.ipv6,
                    allowBypass = allowBypass ?: s.allowBypass,
                    sniff = sniff ?: s.sniff,
                    strictRoute = strictRoute ?: s.strictRoute,
                    mtu = mtuArg ?: s.mtu,
                    logLevel = logLevelArg ?: s.logLevel,
                    perAppMode = nextMode,
                    perAppPackages = nextPackages,
                ),
            )
        }
        error?.let { throw ToolArgumentException(it) }
        val s = after.settings
        val changes = ArrayList<String>()
        if (ipv6 != null) changes.add("ipv6=$ipv6")
        if (allowBypass != null) changes.add("allowBypass=$allowBypass")
        if (sniff != null) changes.add("sniff=$sniff")
        if (strictRoute != null) changes.add("strictRoute=$strictRoute")
        if (mtuArg != null) changes.add("mtu=$mtuArg")
        if (logLevelArg != null) changes.add("logLevel=$logLevelArg")
        if (perAppModeArg != null) changes.add("perAppMode=$perAppModeArg")
        if (perAppPackagesArg != null) changes.add("perAppPackages=${s.perAppPackages.joinToString(",", "[", "]")}")
        return "已更新设置：${changes.joinToString("，")}。当前 perAppMode=${s.perAppMode}，共 ${s.perAppPackages.size} 个应用包名。$AI_RELOAD_HINT"
    }

    // ================================================================== profiles

    private fun selectProfile(args: ToolArgs): String {
        val id = args.string("id")?.trim().orEmpty()
        val name = args.string("name")?.trim().orEmpty()
        if (id.isEmpty() && name.isEmpty()) {
            throw ToolArgumentException("必须提供节点 id 或 name（可用 list_profiles 查看节点）")
        }
        var picked: Profile? = null
        var switched = false
        repo.update(label = AI_SNAPSHOT_PREFIX + "select_profile") { data ->
            val profile = resolveProfile(data.profiles, id.ifEmpty { null }, name.ifEmpty { null })
            picked = profile
            if (data.settings.activeProfileId == profile.id) return@update data
            switched = true
            data.copy(settings = data.settings.copy(activeProfileId = profile.id))
        }
        val profile = picked ?: throw ToolArgumentException("找不到指定的节点")
        val json = profileJson(profile, active = true)
        return if (switched) {
            "已将当前节点切换为 ${json}。$AI_RELOAD_HINT"
        } else {
            "当前已经是该节点，无需切换：${json}。"
        }
    }

    private fun importProfile(args: ToolArgs): String {
        val link = args.string("link")?.trim().orEmpty()
        if (link.isEmpty()) throw ToolArgumentException("缺少必填参数 link（节点分享链接，可一次粘贴多条，每行一条）")
        val newName = args.string("name")?.trim().orEmpty()
        val select = args.boolean("select") ?: true
        val parsed = try {
            ShareLinkParser.parse(link, null)
        } catch (e: Exception) {
            throw ToolArgumentException("解析分享链接失败：${aiTruncate(e.message ?: e.javaClass.simpleName, 200)}")
        }
        if (parsed.profiles.isEmpty()) {
            val detail = aiTruncate(parsed.errors.take(3).joinToString("；"), 300)
            return "错误：没有解析出任何可用节点" + (if (detail.isNotEmpty()) "（$detail）" else "，请检查分享链接格式") + "。"
        }
        val incoming = parsed.profiles.mapIndexed { index, profile ->
            if (index == 0 && newName.isNotEmpty()) profile.copy(name = newName) else profile
        }
        var selectedName: String? = null
        val after = repo.update(label = AI_SNAPSHOT_PREFIX + "import_profile") { data ->
            val incomingIds = incoming.map { it.id }.toSet()
            val merged = data.profiles.filterNot { it.id in incomingIds } + incoming
            val currentActive = data.settings.activeProfileId
            val activeValid = currentActive != null && merged.any { it.id == currentActive }
            val nextActive = when {
                select -> incoming.first().id
                !activeValid -> incoming.first().id
                else -> currentActive
            }
            selectedName = merged.firstOrNull { it.id == nextActive }?.name
            data.copy(profiles = merged, settings = data.settings.copy(activeProfileId = nextActive))
        }
        val names = incoming.map { it.name.take(40) }
        val shown = if (names.size > 8) names.take(8).joinToString("、") + " 等" else names.joinToString("、")
        val sb = StringBuilder("已导入 ${incoming.size} 个节点：$shown。")
        selectedName?.let { sb.append("当前节点：${it.take(40)}。") }
        if (parsed.errors.isNotEmpty()) {
            sb.append("忽略 ${parsed.errors.size} 条无效内容：${aiTruncate(parsed.errors.take(2).joinToString("；"), 200)}。")
        }
        sb.append("当前共有 ${after.profiles.size} 个节点。$AI_RELOAD_HINT")
        return sb.toString()
    }

    // ==================================================================== engine

    private fun getEngineLogs(args: ToolArgs): String {
        val requested = args.int("lines") ?: 40
        if (requested !in 1..120) throw ToolArgumentException("lines 必须在 1 到 120 之间，收到：$requested")
        val st = engine.state.value
        val logs = st.logs.takeLast(requested)
        return buildJsonObject {
            put("vpnStatus", st.status.name)
            put("vpnStatusLabel", aiEngineStatusLabel(st.status))
            if (!st.error.isNullOrBlank()) put("vpnError", aiTruncate(st.error ?: "", 400))
            put("totalLogCount", st.logs.size)
            put("returnedLogCount", logs.size)
            put("logs", buildJsonArray { logs.forEach { add(JsonPrimitive(it)) } })
            if (logs.isEmpty()) put("note", "当前没有引擎日志；如果 VPN 尚未启动过，这是正常的。")
        }.toString()
    }

    private fun reloadEngine(): String {
        val st = engine.state.value
        if (st.status == EngineStatus.STOPPED) {
            return "VPN 当前未运行，无需重载；下次启动时会自动使用最新配置。"
        }
        if (st.status == EngineStatus.STOPPING) return "VPN 正在停止中，无法重载配置。"
        engine.reload()
        return "已请求重载 VPN 配置（当前节点：${st.profileName.ifBlank { "未记录" }}）。配置在后台重新加载，请稍后用 get_state 或 get_engine_logs 确认是否生效。"
    }

    private fun startVpn(): String {
        val st = engine.state.value
        if (st.isActive) {
            return "VPN 已经在运行或启动中（状态：${aiEngineStatusLabel(st.status)}，节点：${st.profileName.ifBlank { "未记录" }}），无需重复启动。"
        }
        if (st.status == EngineStatus.STOPPING) return "VPN 正在停止中，请稍等片刻再启动。"
        val data = repo.data.value
        val configError = try {
            ConfigBuilder.build(data)
            null
        } catch (e: Exception) {
            e.message?.takeIf { it.isNotBlank() } ?: "配置无效"
        }
        if (configError != null) return "错误：无法启动 VPN：$configError。请先导入并选择节点，或检查配置。"
        val active = data.profiles.firstOrNull { it.id == data.settings.activeProfileId }
        engine.start()
        val nodeText = active?.let { "，节点：${it.name}" } ?: ""
        // Wait for the real STARTED / failure state instead of returning "requested" and letting
        // the model guess. This runs on the tool IO dispatcher, so blocking briefly is fine.
        val deadline = System.currentTimeMillis() + 12_000L
        while (System.currentTimeMillis() < deadline) {
            val now = engine.state.value
            if (now.status == EngineStatus.STARTED) {
                return "VPN 已成功启动$nodeText（状态 STARTED）。现在可以调用 test_connection 验证真实连通性。"
            }
            if (now.status == EngineStatus.STOPPED) {
                val reason = now.error?.takeIf { it.isNotBlank() } ?: "未知原因"
                return "错误：VPN 启动失败（状态 STOPPED）：$reason。${if (reason.contains("授权") || reason.contains("permission", ignoreCase = true)) "需要用户在 Nova 首页手动点击连接并在系统 VPN 授权弹窗中允许。" else "请根据 get_engine_logs 排查；若是路由/DNS 被改乱，可用 reset_network_settings 或 undo_all_ai_changes。"}"
            }
            Thread.sleep(250)
        }
        val last = engine.state.value
        return if (last.status == EngineStatus.STARTED) {
            "VPN 已成功启动$nodeText（状态 STARTED）。现在可以调用 test_connection 验证真实连通性。"
        } else {
            "错误：等待 12 秒后 VPN 仍未启动完成（当前状态：${aiEngineStatusLabel(last.status)}）。请查看 get_engine_logs；如果屏幕上出现系统 VPN 授权弹窗，用户需要手动允许；如果没有任何弹窗与错误，请先 stop_vpn 再重试或让用户到 Nova 首页点「一键连接」观察提示。"
        }
    }

    private fun stopVpn(): String {
        val st = engine.state.value
        return when (st.status) {
            EngineStatus.STOPPED -> "VPN 当前未运行，无需断开。"
            EngineStatus.STOPPING -> "VPN 正在断开中，请稍候。"
            else -> {
                engine.stop()
                "已请求断开 VPN 连接，请稍后用 get_state 确认状态。"
            }
        }
    }

    private fun validateConfig(): String {
        val config = try {
            ConfigBuilder.build(repo.data.value)
        } catch (e: IllegalStateException) {
            return "错误：配置无效：${e.message ?: "无法生成配置"}"
        } catch (e: Exception) {
            return "错误：配置生成失败：${e.message ?: e.javaClass.simpleName}"
        }
        val check = runCatching { Libbox.checkConfig(config) }
        if (check.isSuccess) {
            return "配置有效：ConfigBuilder 生成成功（${config.length} 字节），sing-box 内核校验通过。"
        }
        val failure = check.exceptionOrNull()
        if (failure is LinkageError) {
            return "配置有效：ConfigBuilder 生成成功（${config.length} 字节）；当前环境无法加载 sing-box 内核（${failure.javaClass.simpleName}），已跳过内核校验。"
        }
        val reason = aiTruncate(failure?.message ?: failure?.javaClass?.simpleName ?: "未知错误", 600)
        return "错误：sing-box 内核校验未通过：$reason。请检查节点配置、路由规则与 DNS 设置。"
    }

    private fun undoLastAiChange(): String {
        val label = repo.undoLastAiTurn() ?: return "没有可撤销的 AI 更改。"
        val st = engine.state.value
        return if (st.isActive) {
            engine.reload()
            "已撤销上一轮 AI 的全部修改（恢复到该轮开始前的状态），并已请求重载 VPN 使其生效。"
        } else {
            "已撤销上一轮 AI 的全部修改（恢复到该轮开始前的状态）。VPN 当前未运行，下次启动时会使用恢复后的配置。"
        }
    }

    private fun undoAllAiChanges(): String {
        val label = repo.undoAllAiChanges() ?: return "没有可恢复的 AI 修改基线（可能已经撤销过，或清理过快照）。"
        val st = engine.state.value
        return if (st.isActive) {
            engine.reload()
            "已撤销自首次 AI 修改以来的全部 AI 改动（恢复到基线「$label」的记录），并已请求重载 VPN。注意：AI 首次修改之后你手动做过的改动也会一起回退。"
        } else {
            "已撤销自首次 AI 修改以来的全部 AI 改动（恢复到基线「$label」的记录）。VPN 当前未运行，下次启动时会使用恢复后的配置。注意：AI 首次修改之后你手动做过的改动也会一起回退。"
        }
    }

    private fun resetNetworkSettings(): String {
        val before = repo.data.value.settings
        val after = repo.update(AI_SNAPSHOT_PREFIX + "reset_network_settings") { data ->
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
        val active = after.profiles.firstOrNull { it.id == after.settings.activeProfileId }
        return "已恢复默认网络设置：规则模式、内置局域网/本地直连规则（共 ${after.settings.rules.size} 条，原为 ${before.rules.size} 条）、最终出口 proxy、本地 DNS、关闭 IPv6/应用分流/严格路由、开启流量嗅探、MTU 9000、日志等级 info。当前节点保持不变：${active?.name ?: "未选择"}。$AI_RELOAD_HINT 如仍异常可继续用 undo_last_ai_change 或 undo_all_ai_changes。"
    }

    /** Real HTTP probe through the running VPN — works for TCP and UDP-only nodes alike. */
    private fun testConnection(args: ToolArgs): String {
        val st = engine.state.value
        if (st.status != EngineStatus.STARTED) {
            return "错误：VPN 当前未连接（状态：${aiEngineStatusLabel(st.status)}）。请先用 select_profile 选择节点并 start_vpn，启动成功后再调用 test_connection。"
        }
        val url = args.string("url")?.trim().orEmpty().ifBlank {
            repo.data.value.settings.testUrl.trim().ifBlank { "https://www.gstatic.com/generate_204" }
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) throw ToolArgumentException("url 必须以 http:// 或 https:// 开头")
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
        val started = System.nanoTime()
        return try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "Nova/1.0").get().build()).execute().use { resp ->
                val elapsed = ((System.nanoTime() - started) / 1_000_000L).toInt()
                buildJsonObject {
                    put("ok", resp.code in 200..399)
                    put("httpStatus", resp.code)
                    put("elapsedMs", elapsed)
                    put("url", url)
                    put("vpnActive", true)
                    put("activeNode", st.profileName)
                    put("note", "请求由 Nova 应用进程发起，VPN 开启时会经过当前节点；HTTP 2xx/3xx 说明当前链路真实可达。")
                }.toString()
            }
        } catch (e: Exception) {
            val elapsed = ((System.nanoTime() - started) / 1_000_000L).toInt()
            buildJsonObject {
                put("ok", false)
                put("elapsedMs", elapsed)
                put("url", url)
                put("vpnActive", true)
                put("activeNode", st.profileName)
                put("error", aiTruncate(e.message ?: e.javaClass.simpleName, 200))
                put("hint", "可能是当前节点超时、链路不通或目标站点被屏蔽；可查看 get_engine_logs，或换节点后重试。不要仅凭一次失败大改路由。")
            }.toString()
        }
    }

    // ============================================================ JSON converters

    private fun profileJson(profile: Profile, active: Boolean): JsonObject = buildJsonObject {
        put("id", profile.id)
        put("name", profile.name)
        put("type", profile.type)
        put("typeLabel", protocolLabel(profile.type))
        put("server", profile.server)
        put("port", profile.port)
        put("group", profile.group)
        put("latencyMs", profile.latencyMs?.let { JsonPrimitive(it) } ?: JsonNull)
        put("active", active)
        put("subscriptionId", profile.subscriptionId?.let { JsonPrimitive(it) } ?: JsonNull)
    }

    private fun displayRuleName(rule: RouteRule): String =
        rule.name.trim().ifEmpty { routeKindLabel(rule.kind) + rule.value.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty() }

    private fun routeRuleJson(rule: RouteRule, index: Int? = null): JsonObject = buildJsonObject {
        if (index != null) put("index", index)
        put("id", rule.id)
        put("name", rule.name)
        put("displayName", displayRuleName(rule))
        put("kind", rule.kind)
        put("kindLabel", routeKindLabel(rule.kind))
        put("value", rule.value)
        put("action", rule.action)
        put("outbound", rule.outbound)
        put("enabled", rule.enabled)
        put("effect", actionLabel(rule))
    }

    private fun dnsServerJson(server: DnsServer): JsonObject = buildJsonObject {
        put("tag", server.tag)
        put("type", server.type)
        if (server.server.isNotBlank()) put("server", server.server)
        if (server.serverPort > 0) put("serverPort", server.serverPort)
        if (server.path.isNotBlank()) put("path", server.path)
        if (server.tlsServerName.isNotBlank()) put("tlsServerName", server.tlsServerName)
        if (server.insecure) put("insecure", true)
        if (server.detour.isNotBlank()) put("detour", server.detour)
        if (server.domainResolver.isNotBlank()) put("domainResolver", server.domainResolver)
    }

    private fun dnsRuleJson(rule: DnsRule, index: Int? = null): JsonObject = buildJsonObject {
        if (index != null) put("index", index)
        put("id", rule.id)
        put("name", rule.name)
        put("kind", rule.kind)
        put("kindLabel", routeKindLabel(rule.kind))
        put("value", rule.value)
        put("server", rule.server)
        put("enabled", rule.enabled)
    }

    // ================================================================= resolvers

    private fun findRuleByKeyOrThrow(rules: List<RouteRule>, key: String): RouteRule {
        rules.firstOrNull { it.id == key }?.let { return it }
        val byName = rules.filter { it.name.trim().equals(key, ignoreCase = true) }
        if (byName.size > 1) throw ToolArgumentException("存在多条名为「$key」的路由规则，请改用 id 指定（可用 get_routing 查看）")
        if (byName.size == 1) return byName.first()
        throw ToolArgumentException("找不到路由规则：$key（可用 get_routing 查看现有规则的 id 和名称）")
    }

    private fun resolveRule(rules: List<RouteRule>, id: String?, name: String?): RouteRule {
        if (!id.isNullOrBlank()) rules.firstOrNull { it.id == id.trim() }?.let { return it }
        if (!name.isNullOrBlank()) {
            val key = name.trim()
            rules.firstOrNull { it.id == key }?.let { return it }
            val byName = rules.filter { it.name.trim().equals(key, ignoreCase = true) }
            if (byName.size > 1) throw ToolArgumentException("存在多条名为「$key」的路由规则，请改用 id 指定（可用 get_routing 查看）")
            if (byName.size == 1) return byName.first()
        }
        val target = listOfNotNull(
            id?.takeIf { it.isNotBlank() }?.let { "id=$it" },
            name?.takeIf { it.isNotBlank() }?.let { "name=$it" },
        ).joinToString("，")
        throw ToolArgumentException("找不到路由规则（$target）。可用 get_routing 查看现有规则的 id 和名称")
    }

    private fun resolveDnsRule(rules: List<DnsRule>, key: String): DnsRule {
        rules.firstOrNull { it.id == key }?.let { return it }
        val byName = rules.filter { it.name.trim().equals(key, ignoreCase = true) }
        if (byName.size > 1) throw ToolArgumentException("存在多条名为「$key」的 DNS 规则，请改用 id 指定（可用 get_dns 查看）")
        if (byName.size == 1) return byName.first()
        throw ToolArgumentException("找不到 DNS 规则：$key（可用 get_dns 查看现有规则 id）")
    }

    private fun resolveProfile(profiles: List<Profile>, id: String?, name: String?): Profile {
        if (!id.isNullOrBlank()) profiles.firstOrNull { it.id == id.trim() }?.let { return it }
        if (!name.isNullOrBlank()) {
            val key = name.trim()
            profiles.firstOrNull { it.id == key }?.let { return it }
            val byName = profiles.filter { it.name.trim().equals(key, ignoreCase = true) }
            if (byName.size > 1) throw ToolArgumentException("存在多个名为「$key」的节点，请改用 id 指定（可用 list_profiles 查看）")
            if (byName.size == 1) return byName.first()
        }
        val target = listOfNotNull(
            id?.takeIf { it.isNotBlank() }?.let { "id=$it" },
            name?.takeIf { it.isNotBlank() }?.let { "name=$it" },
        ).joinToString("，")
        throw ToolArgumentException("找不到节点（$target）。可用 list_profiles 查看现有节点的 id 和名称")
    }

    // ========================================================== appearance tools

    private fun appearanceBackgroundValue(raw: String): String = when {
        raw.isBlank() -> "none"
        raw.startsWith("file:") -> "uploaded_image"
        else -> raw
    }

    private fun pageStyleJson(style: PageStyle): JsonObject = buildJsonObject {
        put("background_color", style.background.ifBlank { "default" })
        put("card_color", style.card.ifBlank { "default" })
        put("card_alt_color", style.cardAlt.ifBlank { "default" })
        put("accent_color", style.accent.ifBlank { "default" })
        put("hero_color", style.hero.ifBlank { "default" })
        put("background_style", appearanceBackgroundValue(style.backgroundImage))
        put("card_image", if (style.cardImage.startsWith("file:")) "uploaded_image" else "default")
        put("card_alt_image", if (style.cardAltImage.startsWith("file:")) "uploaded_image" else "default")
        put("hero_image", if (style.heroImage.startsWith("file:")) "uploaded_image" else "default")
        put("background_dim_percent", (style.backgroundDim * 100f + 0.5f).toInt())
        put("density", style.density)
        put("overridden", style != PageStyle())
    }

    private fun getAppearance(): String {
        val appearance = repo.data.value.appearance
        return buildJsonObject {
            put("mode", appearance.mode)
            put("paletteId", appearance.paletteId)
            put("customAccent", appearance.customAccent.ifBlank { "" })
            put("dailyRefresh", appearance.dailyRefresh)
            put("brandName", appearance.brandName)
            put("brandIcon", if (appearance.brandIcon.startsWith("file:")) "uploaded_image" else "default")
            put("pages", buildJsonObject {
                for (id in NovaPageIds) {
                    put(id, pageStyleJson(appearance.pages[id] ?: PageStyle()))
                }
            })
            put("availablePalettes", buildJsonArray {
                for (seed in NovaPaletteSeeds) {
                    add(buildJsonObject {
                        put("id", seed.id)
                        put("name", seed.label)
                        put("accent", colorToHex(seed.accent))
                    })
                }
                add(buildJsonObject { put("id", "custom"); put("name", "自定义强调色（配合 customAccent）") })
            })
            put("backgroundStyles", buildJsonArray { BuiltinBackgrounds.forEach { add(JsonPrimitive(if (it.isEmpty()) "none" else it)) } })
            put("densities", buildJsonArray { AI_DENSITIES.forEach { add(JsonPrimitive(it)) } })
            put("pagesList", buildJsonArray { NovaPageIds.forEach { add(buildJsonObject { put("id", it); put("label", pageLabel(it)) }) } })
            put("notes", "每页可独立设置背景色、背景图/渐变、主卡片、次级卡片、强调色、深色卡片颜色和排版密度（density）；主卡片/次级卡片/深色卡片还支持在界面中上传图片（card_image/card_alt_image/hero_image 为 uploaded_image 表示已上传）。颜色均为 #RRGGBB；'default' 表示跟随主题。")
        }.toString()
    }

    private fun setThemeMode(args: ToolArgs): String {
        val mode = args.string("mode")?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少 mode 参数：system（跟随系统）/ light（浅色）/ dark（深色）")
        if (mode !in AI_THEME_MODES) throw ToolArgumentException("mode 只能是 system、light 或 dark，收到「$mode」")
        repo.update(AI_SNAPSHOT_PREFIX + "set_theme_mode") { data ->
            data.copy(appearance = data.appearance.copy(mode = mode))
        }
        val label = when (mode) { "dark" -> "深色模式"; "light" -> "浅色模式"; else -> "跟随系统" }
        return "已将外观模式设为「$label」($mode)。如需同时在浅色/深色之间切换或调整颜色，可用 set_color_palette 或 update_page_style。"
    }

    private fun setColorPalette(args: ToolArgs): String {
        val paletteArg = args.string("paletteId")?.trim()?.lowercase()
        val accentRaw = args.string("customAccent")?.trim()
        val daily = args.boolean("dailyRefresh")
        if (paletteArg == null && accentRaw == null && daily == null) {
            throw ToolArgumentException("至少提供 paletteId、customAccent、dailyRefresh 之一")
        }
        var normalizedAccent: String? = null
        if (accentRaw != null) {
            val c = parseHexColor(accentRaw)
                ?: throw ToolArgumentException("customAccent 需要 #RRGGBB 格式的颜色，例如 #4D6FC0")
            normalizedAccent = colorToHex(c)
        }
        val updated = repo.update(AI_SNAPSHOT_PREFIX + "set_color_palette") { data ->
            val app = data.appearance
            val id = when {
                paletteArg != null -> paletteArg
                normalizedAccent != null -> "custom"
                else -> app.paletteId
            }
            if (id !in AI_PALETTE_IDS) {
                throw ToolArgumentException("paletteId 无效：$id。可选：${AI_PALETTE_IDS.joinToString("、")}")
            }
            val custom = normalizedAccent ?: app.customAccent
            if (id == "custom" && parseHexColor(custom) == null) {
                throw ToolArgumentException("使用自定义配色时需要同时提供 customAccent（#RRGGBB），或先选择一个预设 paletteId")
            }
            data.copy(
                appearance = app.copy(
                    paletteId = id,
                    customAccent = custom,
                    dailyRefresh = daily ?: app.dailyRefresh,
                ),
            )
        }
        val app = updated.appearance
        val seedName = NovaPaletteSeeds.firstOrNull { it.id == app.paletteId }?.label ?: "自定义 ${app.customAccent}"
        val dailyText = if (app.dailyRefresh) "；每日刷新已开启（当天会按日期轮换配色）" else ""
        return "已将基础配色设为「$seedName」(${app.paletteId})$dailyText。"
    }

    private fun normalizeStyleColor(raw: String?, key: String): String? {
        if (raw == null) return null
        val t = raw.trim()
        if (t.isEmpty() || t.equals("default", ignoreCase = true)) return ""
        val c = parseHexColor(t)
            ?: throw ToolArgumentException("参数「$key」需要 #RRGGBB 格式，例如 #F8F3EB；传空字符串或 default 可恢复跟随主题")
        return colorToHex(c)
    }

    private fun normalizeBgStyle(raw: String?): String? {
        if (raw == null) return null
        val v = raw.trim().lowercase()
        val canonical = if (v == "none" || v == "default") "" else v
        if (canonical !in BuiltinBackgrounds) {
            throw ToolArgumentException("background_style 只能是：${AI_BG_STYLES.joinToString("、")}（none 表示移除背景图/渐变）")
        }
        return canonical
    }

    private fun requirePageArg(raw: String?): String {
        val page = raw?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少 page 参数：home（首页）、nodes（节点）、routing（路由）、ai（AI）、settings（设置）")
        if (page !in NovaPageIds) throw ToolArgumentException("page 无效：$page。可选：${NovaPageIds.joinToString("、")}")
        return page
    }

    private fun updatePageStyle(args: ToolArgs): String {
        val page = requirePageArg(args.string("page"))
        val reset = args.boolean("reset_page") ?: false
        val bg = normalizeStyleColor(args.string("background_color"), "background_color")
        val card = normalizeStyleColor(args.string("card_color"), "card_color")
        val cardAlt = normalizeStyleColor(args.string("card_alt_color"), "card_alt_color")
        val accent = normalizeStyleColor(args.string("accent_color"), "accent_color")
        val hero = normalizeStyleColor(args.string("hero_color"), "hero_color")
        if (!hero.isNullOrEmpty()) {
            val lum = parseHexColor(hero)?.luminance() ?: 1f
            if (lum > 0.52f) throw ToolArgumentException("hero_color（深色卡片）颜色过亮，白色文字会看不清；请选较深的颜色，如 #2C2420、#312E81、#22382E")
        }
        val bgStyle = normalizeBgStyle(args.string("background_style"))
        val clearImage = args.boolean("clear_background_image") ?: false
        val dimPercent = args.int("background_dim")
        if (dimPercent != null && dimPercent !in 0..85) throw ToolArgumentException("background_dim 为 0–85 的整数（百分比遮罩浓度）")
        val density = args.string("density")?.trim()?.lowercase()
        if (density != null && density !in AI_DENSITIES) throw ToolArgumentException("density 只能是 compact（紧凑）、cozy（舒适）、spacious（宽松）")
        if (!reset && bg == null && card == null && cardAlt == null && accent == null && hero == null && bgStyle == null && !clearImage && dimPercent == null && density == null) {
            throw ToolArgumentException("没有提供任何样式字段。可用：background_color、card_color、card_alt_color、accent_color、hero_color、background_style、background_dim、density、reset_page、clear_background_image")
        }
        val updated = repo.update(AI_SNAPSHOT_PREFIX + "update_page_style") { data ->
            val app = data.appearance
            var s = if (reset) PageStyle() else (app.pages[page] ?: PageStyle())
            if (!reset) {
                bg?.let { s = s.copy(background = it) }
                card?.let { s = s.copy(card = it) }
                cardAlt?.let { s = s.copy(cardAlt = it) }
                accent?.let { s = s.copy(accent = it) }
                hero?.let { s = s.copy(hero = it) }
                bgStyle?.let { s = s.copy(backgroundImage = it) }
                if (clearImage) s = s.copy(backgroundImage = "")
                dimPercent?.let { s = s.copy(backgroundDim = it / 100f) }
                density?.let { s = s.copy(density = it) }
            }
            data.copy(appearance = app.copy(pages = app.pages + (page to s)))
        }
        val style = updated.appearance.pages[page] ?: PageStyle()
        return "已更新「${pageLabel(page)}」页面样式：${pageStyleJson(style)}"
    }

    private fun updatePageLayout(args: ToolArgs): String {
        val page = requirePageArg(args.string("page"))
        val density = args.string("density")?.trim()?.lowercase()
            ?: throw ToolArgumentException("缺少 density 参数：compact（紧凑）/ cozy（舒适）/ spacious（宽松）")
        if (density !in AI_DENSITIES) throw ToolArgumentException("density 只能是 compact、cozy 或 spacious")
        repo.update(AI_SNAPSHOT_PREFIX + "update_page_layout") { data ->
            val app = data.appearance
            val old = app.pages[page] ?: PageStyle()
            data.copy(appearance = app.copy(pages = app.pages + (page to old.copy(density = density))))
        }
        return "已将「${pageLabel(page)}」页面的排版密度设为「${densityLabel(density)}」($density)。紧凑会缩小卡片和文字密度，宽松则会放大。"
    }

    private fun resetAppearance(args: ToolArgs): String {
        val pageRaw = args.string("page")
        if (pageRaw != null && pageRaw.isNotBlank()) {
            val page = requirePageArg(pageRaw)
            repo.update(AI_SNAPSHOT_PREFIX + "reset_appearance") { data ->
                data.copy(appearance = data.appearance.copy(pages = data.appearance.pages - page))
            }
            return "已重置「${pageLabel(page)}」页面的外观覆盖（背景、背景图、卡片颜色、强调色、排版密度），其他页面与全局主题保持不变。"
        }
        repo.update(AI_SNAPSHOT_PREFIX + "reset_appearance") { data ->
            data.copy(appearance = AppearanceSettings())
        }
        return "已一键恢复原版外观：主题模式恢复为跟随系统、基础配色恢复为原版暖杏色、所有页面自定义背景/矩形/图片/排版已清除，软件名称与图标恢复为 Nova 默认。节点、订阅、路由与 AI 服务商配置未受影响。"
    }

    private fun setBrandName(args: ToolArgs): String {
        val raw = args.string("name") ?: throw ToolArgumentException("缺少 name 参数（软件显示名称，1-16 个字符）")
        val name = raw.replace("\n", " ").trim()
        if (name.isEmpty()) throw ToolArgumentException("软件名称不能为空；如需恢复默认请用 reset_appearance 或把名称设为 Nova")
        if (name.length > 16) throw ToolArgumentException("软件名称过长（最多 16 个字符），请缩短后再试")
        repo.update(AI_SNAPSHOT_PREFIX + "set_brand_name") { data ->
            data.copy(appearance = data.appearance.copy(brandName = name))
        }
        return "已将应用内显示名称设为「$name」，会立即出现在首页大标题与 AI 页面标题（以及设置页「关于」）。注意：Android 不允许普通应用在运行时改写系统应用抽屉里的名称/图标；桌面快捷方式的自定义名称与图标需要由用户在「主题与配色 → 软件名称与图标」里点击生成并由系统确认。"
    }

    // ============================================================== creative features
    // 创造模式 lets the model design persistent new features for itself. A feature is a named,
    // ordered pipeline of existing Nova tools with preset arguments; it is shown as a runnable
    // card in 「我的创造」. Only base tools are allowed inside a feature (no recursion, no
    // arbitrary code), and every create/update/delete goes through repo.update(label=...) so it
    // participates in the normal undo snapshots.

    private suspend fun runCreativeTool(name: String, obj: JsonObject): String = when (name) {
        "create_feature" -> createFeatureTool(obj)
        "update_feature" -> updateFeatureTool(obj)
        "delete_feature" -> deleteFeatureTool(obj)
        "list_features" -> listFeaturesTool()
        "run_feature" -> runFeatureTool(obj)
        "create_plugin" -> createPluginTool(obj)
        "update_plugin" -> updatePluginTool(obj)
        "delete_plugin" -> deletePluginTool(obj)
        "list_plugins" -> listPluginsTool()
        "set_plugin_enabled" -> setPluginEnabledTool(obj)
        else -> "错误：未知的创造模式工具 $name"
    }

    private fun jsonString(obj: JsonObject, key: String): String? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: throw ToolArgumentException("参数「$key」应为字符串")
        return p.contentOrNull
    }

    private fun findFeature(obj: JsonObject): NovaFeature {
        val id = jsonString(obj, "id")?.trim().orEmpty()
        val name = jsonString(obj, "name")?.trim().orEmpty()
        val all = repo.data.value.features
        val found = when {
            id.isNotEmpty() -> all.firstOrNull { it.id == id }
            name.isNotEmpty() -> all.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            else -> null
        }
        if (found == null) {
            val hint = if (all.isEmpty()) "当前还没有自造功能，请先用 create_feature 创建。"
            else "现有功能：${all.joinToString("、") { "「${it.name}」(${it.id})" }}"
            throw ToolArgumentException("找不到${if (id.isNotEmpty()) " id=$id 的" else if (name.isNotEmpty()) "名称为「$name」的" else "目标"}自造功能。$hint")
        }
        return found
    }

    private fun parseFeatureSteps(obj: JsonObject, required: Boolean): List<FeatureStep>? {
        val el = obj["steps"] ?: return if (required) throw ToolArgumentException("缺少 steps：至少需要 1 个步骤") else null
        if (el is JsonNull) return if (required) throw ToolArgumentException("steps 不能为空") else null
        val arr = el as? JsonArray ?: throw ToolArgumentException("参数「steps」应为步骤对象数组")
        if (arr.isEmpty()) throw ToolArgumentException("steps 至少需要 1 个可执行步骤")
        if (arr.size > 12) throw ToolArgumentException("steps 最多 12 步，请拆成多个功能")
        val allowed = tools.map { it.name }.toSet()
        val result = ArrayList<FeatureStep>()
        for ((index, item) in arr.withIndex()) {
            val n = index + 1
            val stepObj = item as? JsonObject ?: throw ToolArgumentException("第 $n 步应为 {\"tool\":\"工具名\",\"arguments\":{…}} 对象")
            val tool = jsonString(stepObj, "tool")?.trim().orEmpty()
            if (tool.isEmpty()) throw ToolArgumentException("第 $n 步缺少 tool（要调用的已有工具名）")
            if (tool in ALL_CREATIVE_TOOL_NAMES) throw ToolArgumentException("第 $n 步不能把创造/插件类工具「$tool」当作功能步骤；只能使用已有普通工具，例如 set_theme_mode、update_page_style、start_vpn、test_connection 等")
            if (tool !in allowed) throw ToolArgumentException("第 $n 步的工具「$tool」不存在。可用工具：${allowed.sorted().joinToString(", ")}")
            val argEl = stepObj["arguments"]
            val argsJson = when (argEl) {
                null, is JsonNull -> "{}"
                is JsonObject -> argEl.toString()
                is JsonPrimitive -> argEl.contentOrNull ?: "{}"
                else -> throw ToolArgumentException("第 $n 步的 arguments 应为 JSON 对象（或 JSON 对象字符串）")
            }
            val argsObj = try {
                AiJson.parseToJsonElement(argsJson.ifBlank { "{}" }) as? JsonObject
            } catch (e: Exception) {
                throw ToolArgumentException("第 $n 步 arguments 不是有效 JSON：${aiTruncate(e.message ?: "解析失败", 80)}")
            } ?: throw ToolArgumentException("第 $n 步的 arguments 必须是 JSON 对象，例如 {\"mode\":\"dark\"}")
            result.add(FeatureStep(tool = tool, arguments = argsObj.toString()))
        }
        return result
    }

    private fun createFeatureTool(obj: JsonObject): String {
        val name = jsonString(obj, "name")?.trim().orEmpty().take(30)
        if (name.isEmpty()) throw ToolArgumentException("缺少功能名称 name（1-30 个字）")
        if (repo.data.value.features.any { it.name.trim().equals(name, ignoreCase = true) }) {
            throw ToolArgumentException("已经存在同名功能「$name」。如需修改请用 update_feature；想另做请换一个名称。")
        }
        val steps = parseFeatureSteps(obj, required = true) ?: throw ToolArgumentException("缺少 steps")
        val desc = jsonString(obj, "description")?.trim().orEmpty().take(160)
        val icon = jsonString(obj, "icon")?.trim().orEmpty().take(4).ifEmpty { "✨" }
        val feature = NovaFeature(
            id = "feat_" + newId().take(8),
            name = name,
            description = desc,
            icon = icon,
            steps = steps,
        )
        repo.upsertFeature(feature, label = "AI: 创造功能「$name」")
        return "已创建自造功能「${feature.name}」（id=${feature.id}，图标 ${feature.icon}，${steps.size} 步：${steps.joinToString(" → ") { it.tool }}）。它已出现在客户端 AI 页的「我的创造」区域，用户可以点卡片直接运行，也可以让你用 run_feature 运行。请简要告诉用户这个功能能做什么、点击哪里运行；不要声称已经改写了 APK 或添加了任意原生代码。"
    }

    private fun updateFeatureTool(obj: JsonObject): String {
        val id = jsonString(obj, "id")?.trim().orEmpty()
        val lookupName = jsonString(obj, "name")?.trim().orEmpty()
        val all = repo.data.value.features
        val existing = (if (id.isNotEmpty()) all.firstOrNull { it.id == id } else if (lookupName.isNotEmpty()) all.firstOrNull { it.name.trim().equals(lookupName, ignoreCase = true) } else null)
            ?: throw ToolArgumentException("找不到要修改的功能，请提供正确的 id 或 name。" + if (all.isEmpty()) "当前还没有自造功能。" else "现有：${all.joinToString("、") { it.name }}")
        val newNameRaw = jsonString(obj, "newName")?.trim().orEmpty().take(30)
        val newName = newNameRaw.ifEmpty { existing.name }
        if (!newName.equals(existing.name, ignoreCase = true) && all.any { it.id != existing.id && it.name.trim().equals(newName, ignoreCase = true) }) {
            throw ToolArgumentException("已经存在同名功能「$newName」，请换一个名称。")
        }
        val newDesc = jsonString(obj, "description")?.trim()?.take(160) ?: existing.description
        val newIcon = jsonString(obj, "icon")?.trim().orEmpty().take(4).ifEmpty { existing.icon }
        val newSteps = parseFeatureSteps(obj, required = false) ?: existing.steps
        val updated = existing.copy(name = newName, description = newDesc, icon = newIcon, steps = newSteps)
        if (updated == existing) return "功能「${existing.name}」没有任何变化。"
        repo.upsertFeature(updated, label = "AI: 修改功能「${updated.name}」")
        return "已更新自造功能「${updated.name}」（id=${updated.id}，${updated.steps.size} 步：${updated.steps.joinToString(" → ") { it.tool }}）。卡片与运行逻辑立即生效。"
    }

    private fun deleteFeatureTool(obj: JsonObject): String {
        val existing = findFeature(obj)
        repo.deleteFeature(existing.id, label = "AI: 删除功能「${existing.name}」")
        return "已删除自造功能「${existing.name}」。如需恢复可让用户用撤销功能（undo_last_ai_change）。"
    }

    private fun listFeaturesTool(): String {
        val features = repo.data.value.features
        if (features.isEmpty()) return "当前还没有自造功能。可以在用户提出想要的新功能/快捷操作时用 create_feature 创建。"
        val arr = buildJsonArray {
            for (f in features) {
                add(buildJsonObject {
                    put("id", f.id)
                    put("name", f.name)
                    put("description", f.description)
                    put("icon", f.icon)
                    put("runCount", f.runCount)
                    put("lastRunAt", f.lastRunAt)
                    put("steps", buildJsonArray {
                        for (s in f.steps) add(buildJsonObject {
                            put("tool", s.tool)
                            put("arguments", runCatching { AiJson.parseToJsonElement(s.arguments) }.getOrElse { JsonNull })
                        })
                    })
                })
            }
        }
        return arr.toString()
    }

    private suspend fun runFeatureTool(obj: JsonObject): String {
        val feature = findFeature(obj)
        return runFeatureSteps(feature)
    }

    /** Runs a feature's steps in order via the normal tool executor. Never throws for tool failures. */
    suspend fun runFeatureSteps(feature: NovaFeature, onStep: (index: Int, tool: String) -> Unit = { _, _ -> }): String {
        if (feature.steps.isEmpty()) return "错误：功能「${feature.name}」没有步骤"
        val allowed = tools.map { it.name }.toSet()
        val lines = ArrayList<String>()
        for ((index, step) in feature.steps.withIndex()) {
            if (step.tool !in allowed) return "错误：功能「${feature.name}」第 ${index + 1} 步使用的工具「${step.tool}」不可用"
            onStep(index, step.tool)
            val result = execute(step.tool, step.arguments)
            if (result.trimStart().startsWith("错误")) {
                return "错误：功能「${feature.name}」第 ${index + 1} 步（${step.tool}）失败：${aiTruncate(result, 260)}"
            }
            lines.add("${index + 1}. ${step.tool} → ${aiTruncate(result.replace('\n', ' '), 180)}")
        }
        repo.markFeatureRun(feature.id)
        return "已运行「${feature.name}」（${feature.steps.size} 步）：\n" + lines.joinToString("\n")
    }

    // ============================================================== AI-authored plugins
    // A plugin is real code written by the model (HTML + CSS + JS fragment) and stored in
    // NovaData.plugins. It runs inside a sandboxed WebView at open time and can only reach Nova
    // through the ordinary-tool bridge; faults disable it automatically (see PluginRuntime.kt).

    private fun jsonBoolean(obj: JsonObject, key: String): Boolean? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: throw ToolArgumentException("参数「$key」应为布尔值 true/false")
        return p.booleanOrNull ?: when (p.contentOrNull?.trim()?.lowercase()) {
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off" -> false
            else -> throw ToolArgumentException("参数「$key」应为布尔值 true/false")
        }
    }

    private fun findPlugin(obj: JsonObject): NovaPlugin {
        val id = jsonString(obj, "id")?.trim().orEmpty()
        val name = jsonString(obj, "name")?.trim().orEmpty()
        val all = repo.data.value.plugins
        val found = when {
            id.isNotEmpty() -> all.firstOrNull { it.id == id }
            name.isNotEmpty() -> all.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            else -> null
        }
        if (found == null) {
            val hint = if (all.isEmpty()) "当前还没有自造插件，请先用 create_plugin 创建。"
            else "现有插件：${all.joinToString("、") { "「${it.name}」(${it.id})" }}"
            throw ToolArgumentException("找不到${if (id.isNotEmpty()) " id=$id 的" else if (name.isNotEmpty()) "名称为「$name」的" else "目标"}自造插件。$hint")
        }
        return found
    }

    private fun parsePluginCode(obj: JsonObject, required: Boolean): String? {
        val raw = jsonString(obj, "code") ?: return if (required) throw ToolArgumentException("缺少插件源码 code（HTML/CSS/JavaScript 片段）") else null
        var code = raw.trim()
        // Be forgiving if the model wraps the fragment in a full HTML document: keep only the body content.
        val bodyMatch = Regex("(?is)<body[^>]*>(.*)</body>").find(code)
        if (bodyMatch != null) code = bodyMatch.groupValues[1].trim()
        code = code.replace(Regex("(?is)^\\s*<!DOCTYPE[^>]*>\\s*"), "").trim()
        if (code.isEmpty()) throw ToolArgumentException("插件源码 code 不能为空")
        if (code.length > 30_000) throw ToolArgumentException("插件源码过长（${code.length} 字符），请精简到 30000 字符以内")
        return code
    }

    private fun createPluginTool(obj: JsonObject): String {
        val name = jsonString(obj, "name")?.trim().orEmpty().take(30)
        if (name.isEmpty()) throw ToolArgumentException("缺少插件名称 name（1-30 个字）")
        if (repo.data.value.plugins.any { it.name.trim().equals(name, ignoreCase = true) }) {
            throw ToolArgumentException("已经存在同名插件「$name」。如需修改请用 update_plugin；想另做请换一个名称。")
        }
        val code = parsePluginCode(obj, required = true) ?: throw ToolArgumentException("缺少插件源码 code")
        val desc = jsonString(obj, "description")?.trim().orEmpty().take(160)
        val icon = jsonString(obj, "icon")?.trim().orEmpty().take(4).ifEmpty { "🧩" }
        val now = System.currentTimeMillis()
        val plugin = NovaPlugin(
            id = "plug_" + newId().take(8),
            name = name,
            description = desc,
            icon = icon,
            code = code,
            enabled = true,
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        repo.upsertPlugin(plugin, label = "AI: 创造插件「$name」")
        return "已创建自造插件「${plugin.name}」（id=${plugin.id}，图标 ${plugin.icon}，v1，源码 ${code.length} 字符）。它会持久保存（重启 App 后仍在），并出现在 AI 页「我的插件」区域；用户点击卡片会在沙箱 WebView 中运行你写的 HTML/CSS/JS。若插件脚本在加载或运行时抛错、触发未处理 Promise 拒绝或渲染进程崩溃，Nova 会自动停用它并记录错误。请用中文简要告诉用户这个插件能做什么、点哪里打开、用了哪些 Nova 能力；不要声称可以访问任意系统权限或联网。"
    }

    private fun updatePluginTool(obj: JsonObject): String {
        val id = jsonString(obj, "id")?.trim().orEmpty()
        val lookupName = jsonString(obj, "name")?.trim().orEmpty()
        val all = repo.data.value.plugins
        val existing = (if (id.isNotEmpty()) all.firstOrNull { it.id == id } else if (lookupName.isNotEmpty()) all.firstOrNull { it.name.trim().equals(lookupName, ignoreCase = true) } else null)
            ?: throw ToolArgumentException("找不到要修改的插件，请提供正确的 id 或 name。" + if (all.isEmpty()) "当前还没有自造插件。" else "现有：${all.joinToString("、") { it.name }}")
        val newNameRaw = jsonString(obj, "newName")?.trim().orEmpty().take(30)
        val newName = newNameRaw.ifEmpty { existing.name }
        if (!newName.equals(existing.name, ignoreCase = true) && all.any { it.id != existing.id && it.name.trim().equals(newName, ignoreCase = true) }) {
            throw ToolArgumentException("已经存在同名插件「$newName」，请换一个名称。")
        }
        val newDesc = jsonString(obj, "description")?.trim()?.take(160) ?: existing.description
        val newIcon = jsonString(obj, "icon")?.trim().orEmpty().take(4).ifEmpty { existing.icon }
        val newCode = parsePluginCode(obj, required = false) ?: existing.code
        val updated = existing.copy(
            name = newName,
            description = newDesc,
            icon = newIcon,
            code = newCode,
            enabled = true,
            version = existing.version + 1,
            updatedAt = System.currentTimeMillis(),
            lastError = null,
        )
        if (updated == existing) return "插件「${existing.name}」没有任何变化。"
        repo.upsertPlugin(updated, label = "AI: 修改插件「${updated.name}」")
        return "已更新自造插件「${updated.name}」（id=${updated.id}，v${updated.version}，源码 ${newCode.length} 字符），已清除之前的停用错误并重新启用。请告知用户重新从「我的插件」点开验证；如果仍有报错，日志会记录原因。"
    }

    private fun deletePluginTool(obj: JsonObject): String {
        val existing = findPlugin(obj)
        repo.deletePlugin(existing.id, label = "AI: 删除插件「${existing.name}」")
        return "已删除自造插件「${existing.name}」。如需恢复可通过撤销功能。"
    }

    private fun listPluginsTool(): String {
        val plugins = repo.data.value.plugins
        if (plugins.isEmpty()) return "当前还没有自造插件。用户想要由代码驱动的真正新功能/带界面插件时，用 create_plugin 编写 HTML/CSS/JS 创建。"
        val arr = buildJsonArray {
            for (p in plugins) {
                add(buildJsonObject {
                    put("id", p.id)
                    put("name", p.name)
                    put("description", p.description)
                    put("icon", p.icon)
                    put("enabled", p.enabled)
                    put("version", p.version)
                    put("lastError", p.lastError)
                    put("runCount", p.runCount)
                    put("lastRunAt", p.lastRunAt)
                    put("updatedAt", p.updatedAt)
                    put("code", p.code)
                })
            }
        }
        return arr.toString()
    }

    private fun setPluginEnabledTool(obj: JsonObject): String {
        val existing = findPlugin(obj)
        val enabled = jsonBoolean(obj, "enabled") ?: true
        repo.setPluginEnabled(existing.id, enabled)
        return if (enabled) "已重新启用插件「${existing.name}」，再次打开时会重新运行自检；若仍有错误会自动停用。" else "已停用插件「${existing.name}」，不会自动打开。"
    }

    // ============================================================== tool schemas

    private fun buildTools(): List<NovaTool> = listOf(
        NovaTool(
            name = "get_state",
            description = "读取 Nova 当前状态：VPN 连接状态/速度/运行时长/错误、当前节点、路由模式、最终出站、规则数量、DNS 配置、按应用分流、各项设置、可撤销快照数量，以及 AI 服务商是否已配置 Key。修改配置前应先调用它。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "list_profiles",
            description = "列出所有已导入的节点（不包含密码、UUID 等敏感凭据）。返回每个节点的 id、名称、协议、服务器、端口、分组、延迟、是否为当前节点及所属订阅。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "get_routing",
            description = "读取当前路由配置：路由模式（rule 规则 / global 全局 / direct 直连）、最终出站（proxy 代理 / direct 直连）以及全部路由规则（按匹配顺序，含 id、名称、类型、取值、动作、出站、是否启用和效果）。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "add_route_rule",
            description = "在路由规则末尾新增一条规则（仅在 rule 规则模式下生效）。kind 为匹配类型：domain_suffix 域名后缀、domain_keyword 域名关键词、domain 完整域名、domain_regex 域名正则、ip_cidr IP 段、ip_is_private 私有 IP（无需 value）、port 端口、port_range 端口范围、package_name 应用包名、package_name_regex 包名正则、process_name 进程名、protocol 协议嗅探（tls/http/quic/dns/stun/bittorrent/dtls/ssh/rdp/ntp）、network 网络类型（tcp/udp/icmp）、rule_set 规则集。value 为匹配内容，多个值用英文逗号分隔；ip_is_private 不需要 value。action 为 route（按 outbound 路由，默认）或 reject（直接拒绝）；outbound 为 proxy（走代理，默认）或 direct（直连），action=reject 时忽略。规则按顺序匹配，先命中的先生效。",
            parameters = aiSchema(
                "name" to aiStringProp("规则名称（可选，便于识别和后续按名称修改）"),
                "kind" to aiStringProp("匹配类型", enumValues = AI_ROUTE_KINDS),
                "value" to aiStringProp("匹配内容，多个值用英文逗号分隔（如 google.com, youtube.com）；kind=ip_is_private 时无需提供"),
                "outbound" to aiStringProp("命中后走代理或直连：proxy（走代理，默认）或 direct（直连）；action=reject 时忽略", enumValues = AI_OUTBOUNDS, default = "proxy"),
                "action" to aiStringProp("route=按 outbound 路由（默认），reject=拒绝连接", enumValues = AI_ROUTE_ACTIONS, default = "route"),
                "enabled" to aiBooleanProp("是否启用，默认 true", default = true),
                required = listOf("kind"),
            ),
        ),
        NovaTool(
            name = "update_route_rule",
            description = "修改一条已有路由规则，只更新传入的字段，未传的字段保持不变。用 id 或 name（规则名称，不区分大小写）定位规则，两者同时提供时优先按 id 查找；可先用 get_routing 查看规则。可修改名称（newName）、类型、取值、动作、出站、启用状态。",
            parameters = aiSchema(
                "id" to aiStringProp("要修改的规则 id（与 name 至少提供一个）"),
                "name" to aiStringProp("要修改的规则名称（用于定位，不区分大小写；与 id 至少提供一个）"),
                "newName" to aiStringProp("新的规则名称（可选，仅用于改名；传空字符串可清除名称）"),
                "kind" to aiStringProp("新的匹配类型（不传则不变）", enumValues = AI_ROUTE_KINDS),
                "value" to aiStringProp("新的匹配内容，多个值用英文逗号分隔（不传则不变；改为 ip_is_private 时自动清空）"),
                "outbound" to aiStringProp("新的出站：proxy（走代理）或 direct（直连）", enumValues = AI_OUTBOUNDS),
                "action" to aiStringProp("新的动作：route（路由）或 reject（拒绝）", enumValues = AI_ROUTE_ACTIONS),
                "enabled" to aiBooleanProp("是否启用"),
            ),
        ),
        NovaTool(
            name = "remove_route_rule",
            description = "删除一条路由规则。用 id 或 name（规则名称，不区分大小写）定位；删除后可用 undo_last_ai_change 恢复。",
            parameters = aiSchema(
                "id" to aiStringProp("要删除的规则 id（与 name 至少提供一个）"),
                "name" to aiStringProp("要删除的规则名称（与 id 至少提供一个）"),
            ),
        ),
        NovaTool(
            name = "clear_route_rules",
            description = "清空全部路由规则（包括内置的局域网直连预设规则）；可用 undo_last_ai_change 恢复。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "move_route_rule",
            description = "调整一条路由规则的匹配顺序：direction=up 上移一位（更早匹配），direction=down 下移一位（更晚匹配）。用规则 id 或规则名称定位（参数 id 两者都接受）。",
            parameters = aiSchema(
                "id" to aiStringProp("规则 id（也接受规则名称）"),
                "direction" to aiStringProp("移动方向：up 上移 / down 下移", enumValues = listOf("up", "down")),
                required = listOf("id", "direction"),
            ),
        ),
        NovaTool(
            name = "set_routing_mode",
            description = "设置路由模式：rule=规则分流（按路由规则匹配，未命中走 finalOutbound）、global=全局走代理、direct=全局直连。可同时设置 rule 模式下未命中规则的流量走 proxy 还是 direct。",
            parameters = aiSchema(
                "mode" to aiStringProp("路由模式：rule 规则分流 / global 全局代理 / direct 全局直连", enumValues = AI_MODES),
                "finalOutbound" to aiStringProp("可选：同时设置 rule 模式下未命中规则的流量走 proxy（代理）还是 direct（直连）", enumValues = AI_OUTBOUNDS),
                required = listOf("mode"),
            ),
        ),
        NovaTool(
            name = "set_final_outbound",
            description = "设置规则模式（rule）下未命中任何规则的流量如何处理：proxy=走代理，direct=直连。不影响 global/direct 模式。",
            parameters = aiSchema(
                "outbound" to aiStringProp("proxy=走代理，direct=直连", enumValues = AI_OUTBOUNDS),
                required = listOf("outbound"),
            ),
        ),
        NovaTool(
            name = "get_dns",
            description = "读取完整 DNS 配置：服务器列表（tag、类型、地址、端口、路径、TLS 名称、是否跳过证书校验、经由出口、域名解析器）、默认服务器 final、解析策略 strategy、缓存设置以及 DNS 分流规则（含 id）。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "add_dns_server",
            description = "新增一台 DNS 服务器。tag 为唯一标识（不能含空格/逗号，不能与现有 tag 重复）。type 支持 local（系统 DNS）、udp、tcp、tls（DoT）、https（DoH）、quic（DoQ）、fakeip；除 local 和 fakeip 外必须提供 server（主机名或 IP，不含协议和路径）。serverPort 可选（udp/tcp 默认 53，tls/quic 默认 853，https 默认 443）。path 仅 https 使用（如 /dns-query）。detour 可选 proxy（经代理查询）或留空/直连；不要使用 direct 作为 detour（sing-box 会报 empty direct outbound 错，填 direct 也会按直连/不写 detour 处理）。domainResolver 可选，指定解析该服务器域名所用的已有 DNS 服务器 tag。",
            parameters = aiSchema(
                "tag" to aiStringProp("DNS 服务器唯一标识，例如 dns_ali、doh_google（不能含空格/逗号，不能重复）"),
                "type" to aiStringProp("服务器类型：local / udp / tcp / tls / https / quic / fakeip", enumValues = AI_DNS_TYPES),
                "server" to aiStringProp("服务器地址（主机名或 IP，如 223.5.5.5、dns.google）；type 为 local/fakeip 时不需要"),
                "serverPort" to aiIntegerProp("端口（可选，1-65535；默认 udp/tcp 53，tls/quic 853，https 443）", minimum = 1, maximum = 65535),
                "path" to aiStringProp("DoH 路径（仅 type=https 有效，可选，例如 /dns-query）"),
                "tlsServerName" to aiStringProp("TLS SNI 服务器名称（仅 tls/https/quic 有效，可选；默认使用 server）"),
                "insecure" to aiBooleanProp("是否跳过 TLS 证书校验（仅调试用，默认 false）", default = false),
                "detour" to aiStringProp("经由出口（可选）：proxy=经代理查询；直连请留空（direct 会被视为直连且不写入 detour，避免 sing-box 报错）", enumValues = listOf("proxy", "direct")),
                "domainResolver" to aiStringProp("解析该服务器域名所用的 DNS 服务器 tag（可选，必须是已存在的服务器 tag）"),
                required = listOf("tag", "type"),
            ),
        ),
        NovaTool(
            name = "remove_dns_server",
            description = "按 tag 删除一台 DNS 服务器，同时删除引用它的 DNS 规则；不能删除最后一台服务器。如果删除的是默认服务器（final），final 会自动切换到剩余的第一台服务器。",
            parameters = aiSchema(
                "tag" to aiStringProp("要删除的 DNS 服务器 tag（如先用 get_dns 查看）"),
                required = listOf("tag"),
            ),
        ),
        NovaTool(
            name = "add_dns_rule",
            description = "新增一条 DNS 分流规则：匹配指定域名的查询交给指定的 DNS 服务器解析。kind 支持 domain_suffix、domain_keyword、domain、domain_regex；value 为匹配内容，多个值用英文逗号分隔；server 必须是已存在的 DNS 服务器 tag（可先用 get_dns 查看）。",
            parameters = aiSchema(
                "kind" to aiStringProp("匹配类型：domain_suffix / domain_keyword / domain / domain_regex", enumValues = AI_DNS_RULE_KINDS),
                "value" to aiStringProp("要匹配的域名/关键词，多个值用英文逗号分隔，例如 google.com, youtube.com"),
                "server" to aiStringProp("目标 DNS 服务器 tag（必须已存在）"),
                "name" to aiStringProp("规则名称（可选）"),
                required = listOf("kind", "value", "server"),
            ),
        ),
        NovaTool(
            name = "remove_dns_rule",
            description = "删除一条 DNS 规则。参数 id 填规则 id（也可填规则名称）；可先用 get_dns 查看现有规则。",
            parameters = aiSchema(
                "id" to aiStringProp("DNS 规则 id（或规则名称）"),
                required = listOf("id"),
            ),
        ),
        NovaTool(
            name = "update_dns_settings",
            description = "修改 DNS 全局设置，只更新传入的字段：final=默认 DNS 服务器 tag（必须已存在，可先用 get_dns 查看）、strategy=IP 解析策略（prefer_ipv4 优先 IPv4 / prefer_ipv6 优先 IPv6 / ipv4_only 仅 IPv4 / ipv6_only 仅 IPv6）、disableCache=关闭 DNS 缓存、independentCache=独立缓存。",
            parameters = aiSchema(
                "final" to aiStringProp("默认 DNS 服务器 tag（必须已存在）"),
                "strategy" to aiStringProp("IP 解析策略", enumValues = AI_DNS_STRATEGIES),
                "disableCache" to aiBooleanProp("是否关闭 DNS 缓存"),
                "independentCache" to aiBooleanProp("是否启用独立缓存"),
            ),
        ),
        NovaTool(
            name = "update_settings",
            description = "修改应用的常规设置，只更新传入的字段：ipv6=是否允许 IPv6、allowBypass=是否允许绕过 VPN 的流量、sniff=启用协议嗅探、strictRoute=严格路由、mtu=MTU（1280-65535）、logLevel=日志级别（debug/info/warn/error）、perAppMode=按应用分流模式（off 关闭 / include 仅所选应用走 VPN / exclude 所选应用不走 VPN）、perAppPackages=按应用分流的 Android 应用包名列表。启用 include/exclude 时包名列表不能为空。",
            parameters = aiSchema(
                "ipv6" to aiBooleanProp("是否允许 IPv6"),
                "allowBypass" to aiBooleanProp("是否允许绕过 VPN 的流量"),
                "sniff" to aiBooleanProp("是否启用协议嗅探"),
                "strictRoute" to aiBooleanProp("是否启用严格路由"),
                "mtu" to aiIntegerProp("TUN MTU，范围 1280-65535（默认 9000）", minimum = 1280, maximum = 65535),
                "logLevel" to aiStringProp("日志级别：debug / info / warn / error", enumValues = AI_LOG_LEVELS),
                "perAppMode" to aiStringProp("按应用分流模式：off 关闭 / include 仅所选应用走 VPN / exclude 所选应用不走 VPN", enumValues = AI_PER_APP_MODES),
                "perAppPackages" to aiStringArrayProp("按应用分流的 Android 应用包名列表，例如 [\"com.tencent.mm\", \"com.example.app\"]"),
            ),
        ),
        NovaTool(
            name = "select_profile",
            description = "切换当前使用的节点（当前节点决定 proxy 出站，是「全局」和「规则」模式下代理流量的出口）。用 id 或 name（节点名称，不区分大小写）指定，至少提供一个，同时提供时优先按 id 查找。可先用 list_profiles 查看。",
            parameters = aiSchema(
                "id" to aiStringProp("节点 id（与 name 至少提供一个）"),
                "name" to aiStringProp("节点名称（与 id 至少提供一个）"),
            ),
        ),
        NovaTool(
            name = "import_profile",
            description = "从分享链接导入一个或多个节点。link 可包含一条或多条节点链接（每行一条），支持 ss://、vmess://、vless://、trojan://、hysteria2://、hy2://、tuic://、socks://、socks5://、http://、https:// 代理链接。name 可选：只重命名第一个成功导入的节点。select 默认 true：导入后把第一个节点设为当前节点。",
            parameters = aiSchema(
                "link" to aiStringProp("节点分享链接，可一次粘贴多条（每行一条）"),
                "name" to aiStringProp("可选：给第一个成功导入的节点重命名"),
                "select" to aiBooleanProp("导入后是否把第一个导入的节点设为当前节点（默认 true；当前没有节点时也会自动选中）", default = true),
                required = listOf("link"),
            ),
        ),
        NovaTool(
            name = "get_engine_logs",
            description = "读取 VPN 引擎最近的运行日志与错误信息，用于排查连接失败。lines 为返回的日志行数，默认 40，最大 120。",
            parameters = aiSchema(
                "lines" to aiIntegerProp("返回最近多少行日志（1-120，默认 40）", minimum = 1, maximum = 120, default = 40),
            ),
        ),
        NovaTool(
            name = "reload_engine",
            description = "让正在运行的 VPN 立即重新加载配置，使修改后的节点、路由规则、DNS 或设置生效。仅当 VPN 正在运行时有效（启动中会排队，启动完成后自动应用）。VPN 未运行时无需调用，下次启动会自动使用最新配置。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "start_vpn",
            description = "启动 VPN（需要系统已授予 VPN 权限）。如果用户从未授权过，启动会失败并在状态中显示缺少授权的错误，此时需要提示用户在 Nova 首页手动点击连接并在系统弹窗中允许。启动后可用 get_state 或 get_engine_logs 确认结果。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "stop_vpn",
            description = "断开 VPN 连接（停止 VPN 服务）。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "validate_config",
            description = "校验当前 Nova 配置能否生成合法的 sing-box 配置并交给内核校验（不会启动 VPN）。返回「配置有效」或具体错误原因。修改节点、路由、DNS、设置后可调用它检查。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "undo_last_ai_change",
            description = "撤销上一轮 AI 的全部修改（同一个用户请求中 AI 调用的所有修改工具会一起回滚到该轮开始前的状态），而不是只撤回最后一个工具调用。如果 VPN 正在运行会自动重载使其生效。注意：最多保留最近 8 个修改快照，跨多轮的旧记录可能已被滚动清理；要恢复到第一次 AI 修改之前请用 undo_all_ai_changes。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "undo_all_ai_changes",
            description = "撤销自首次 AI 修改以来 AI 做过的全部改动：恢复到 AI 第一次修改之前的基线配置（外观、路由、DNS、设置、节点列表等整体恢复）。如果用户说“把 AI 的操作全部撤回/还原到之前”优先用这个。注意：AI 首次修改之后用户手动做的改动也会一并回退；AI 历史对话与聊天记录不清除。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "reset_network_settings",
            description = "把网络配置恢复为 Nova 默认值：规则模式（rule）、内置默认路由规则（仅局域网/本地域名直连）、最终出口 proxy、默认本地 DNS、关闭 IPv6、关闭应用分流、关闭严格路由、开启流量嗅探、MTU 9000、日志等级 info。保留当前节点、订阅、外观和 AI 服务商。适合路由/DNS 被改乱后恢复。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "test_connection",
            description = "真实连通性测试：在 VPN 已连接时，由 Nova 应用进程经当前 VPN 隧道发起一次 HTTP(S) GET 请求，返回 ok、HTTP 状态码、耗时（毫秒）或错误原因。适用于所有协议（包括 Hysteria2/TUIC 等不能用 TCP 探测的 UDP 节点）。url 可选，默认 https://www.gstatic.com/generate_204；排查“节点能不能用”时使用。VPN 未连接时请先 start_vpn。",
            parameters = aiSchema(
                "url" to aiStringProp("可选：要测试的 http(s) URL，默认 https://www.gstatic.com/generate_204"),
            ),
        ),
        NovaTool(
            name = "get_appearance",
            description = "读取 Nova 的外观设置：深浅模式（system/light/dark）、基础配色 paletteId、自定义强调色、是否每日刷新，以及每个页面（home 首页、nodes 节点、routing 路由、ai、settings 设置）独立的背景色、背景图/渐变、主卡片/次级卡片/强调色/深色卡片颜色和排版密度。还会返回可用配色列表与可选背景样式。修改外观前先调用它。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "set_theme_mode",
            description = "切换整个 Nova 的明暗模式：system=跟随系统，light=浅色模式，dark=深色模式。只影响外观，不会重载 VPN。",
            parameters = aiSchema(
                "mode" to aiStringProp("system 跟随系统 / light 浅色 / dark 深色", enumValues = AI_THEME_MODES),
                required = listOf("mode"),
            ),
        ),
        NovaTool(
            name = "set_color_palette",
            description = "设置全局基础配色。paletteId 选择预设色板：caramel 原版暖杏、ocean 海盐蓝、teal 湖水青、forest 森林绿、olive 橄榄、wheat 燕麦、rose 樱粉、violet 葡萄紫、lilac 香芋紫、slate 雾灰、custom 自定义；同时传 customAccent（#RRGGBB，如 #4D6FC0）可设置自定义强调色并默认切换到 custom。dailyRefresh=true 开启「每日刷新」，每天按日期自动轮换预设配色；传 false 关闭。至少提供一个参数。此工具只改全局配色，页面级覆盖请用 update_page_style。",
            parameters = aiSchema(
                "paletteId" to aiStringProp("配色 id：caramel/ocean/teal/forest/olive/wheat/rose/violet/lilac/slate/custom", enumValues = AI_PALETTE_IDS),
                "customAccent" to aiStringProp("自定义强调色 #RRGGBB；提供后若未指定 paletteId 则自动使用 custom 配色"),
                "dailyRefresh" to aiBooleanProp("是否开启每日刷新配色"),
            ),
        ),
        NovaTool(
            name = "update_page_style",
            description = "自定义某一个页面的外观，每个页面相互独立。可设置页面背景色 background_color、背景图/渐变 background_style（none/aurora 极光/sunset 日落/mint 薄荷/night 星夜/paper 纸纹/grid 网格）、背景遮罩百分比 background_dim（0-85）、主卡片（矩形）颜色 card_color、次级卡片/色块颜色 card_alt_color、强调色 accent_color、深色英雄卡片颜色 hero_color（必须是深色，否则白字看不清）、排版密度 density（compact 紧凑/cozy 舒适/spacious 宽松）。颜色均为 #RRGGBB；传空字符串或 default 可清除该项跟随主题；传 reset_page=true 可清除该页全部自定义。未传的字段保持不变。设置背景色为深色时该页会自动切到深色文字风格。",
            parameters = aiSchema(
                "page" to aiStringProp("页面：home 首页 / nodes 节点 / routing 路由 / ai / settings 设置", enumValues = NovaPageIds),
                "background_color" to aiStringProp("页面背景色 #RRGGBB；空字符串或 default 清除"),
                "background_style" to aiStringProp("背景图/渐变：none 无、aurora 极光、sunset 日落、mint 薄荷、night 星夜、paper 纸纹、grid 网格", enumValues = AI_BG_STYLES),
                "background_dim" to aiIntegerProp("背景遮罩浓度百分比 0-85（越大背景越暗）", minimum = 0, maximum = 85),
                "card_color" to aiStringProp("主卡片（矩形）颜色 #RRGGBB；空字符串或 default 清除"),
                "card_alt_color" to aiStringProp("次级卡片/色块颜色 #RRGGBB；空字符串或 default 清除"),
                "accent_color" to aiStringProp("该页强调色 #RRGGBB（按钮、选中态、强调标签）；空字符串或 default 清除"),
                "hero_color" to aiStringProp("深色英雄卡片颜色 #RRGGBB，必须是较深的颜色（如 #2C2420、#312E81、#22382E）"),
                "density" to aiStringProp("页面排版密度：compact 紧凑 / cozy 舒适 / spacious 宽松", enumValues = AI_DENSITIES),
                "reset_page" to aiBooleanProp("设为 true 时清除该页面所有自定义（背景、卡片、强调色、背景图、密度）", default = false),
                required = listOf("page"),
            ),
        ),
        NovaTool(
            name = "update_page_layout",
            description = "调整某个页面的排版密度（页面布局）：compact 紧凑（整体缩小）、cozy 舒适（默认）、spacious 宽松（整体放大）。只影响指定页面，等同 update_page_style 的 density 参数。",
            parameters = aiSchema(
                "page" to aiStringProp("页面：home 首页 / nodes 节点 / routing 路由 / ai / settings 设置", enumValues = NovaPageIds),
                "density" to aiStringProp("排版密度：compact 紧凑 / cozy 舒适 / spacious 宽松", enumValues = AI_DENSITIES),
                required = listOf("page", "density"),
            ),
        ),
        NovaTool(
            name = "reset_appearance",
            description = "恢复原版外观。不传 page 时一键重置全部外观：主题模式恢复跟随系统、基础配色恢复原版、所有页面的独立背景/背景图/矩形配色/卡片图片/排版密度清除，软件名称与图标恢复为 Nova 默认；传 page（home/nodes/routing/ai/settings）只重置该页面的外观覆盖。不会改动节点、订阅、路由、DNS 或 AI 服务商配置。",
            parameters = aiSchema(
                "page" to aiStringProp("可选：只重置某个页面（home/nodes/routing/ai/settings）；不传则重置全部外观", enumValues = NovaPageIds),
            ),
        ),
        NovaTool(
            name = "set_brand_name",
            description = "自定义 Nova 在应用内显示的软件名称（1-16 个字符），用于首页大标题、AI 页面标题和设置页关于。应用抽屉（桌面）上的应用名称由 Android 系统清单决定，普通应用运行时无法改写；如需自定义桌面图标与名称，请提示用户在「主题与配色工作室 → 软件名称与图标」里点「生成自定义桌面快捷方式」，由系统弹窗确认。",
            parameters = aiSchema(
                "name" to aiStringProp("新的软件显示名称（1-16 个字符），例如 Nova、星标管家、Nova Pro"),
                required = listOf("name"),
            ),
        ),
    )
}

private fun buildCreativeTools(): List<NovaTool> {
    val stepsProp = buildJsonObject {
        put("type", "array")
        put("description", "按顺序执行的步骤（1-12 步）。每步调用一个已有普通工具（不能是创造类工具），参数格式与该工具直接调用时完全相同。")
        put("items", buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("tool", buildJsonObject { put("type", "string"); put("description", "已有普通工具名，如 set_theme_mode、set_color_palette、update_page_style、update_page_layout、update_settings、add_route_rule、set_routing_mode、select_profile、start_vpn、stop_vpn、test_connection、update_dns_settings 等") })
                put("arguments", buildJsonObject { put("type", "object"); put("description", "传给该工具的参数对象，例如 {\"mode\":\"dark\"}；可为空对象 {}") })
            })
            put("required", buildJsonArray { add(JsonPrimitive("tool")) })
        })
    }
    return listOf(
        NovaTool(
            name = "create_feature",
            description = "【创造模式】给 Nova 自己造一个持久化的新功能。功能会作为卡片出现在 AI 页「我的创造」区域，用户点击即可按顺序执行你定义的步骤；它由已有普通工具组合而成，不是任意代码/APK 修改。当用户想要新的快捷操作、组合功能、自动化按钮时使用。先用 list_features 查重；name 不要重复。icon 用 1 个 emoji（如 🌙 ⚡ 🎨 🚀）。",
            parameters = aiSchema(
                "name" to aiStringProp("功能名称（1-30 字），例如「一键夜间模式」「连接前三连测」"),
                "description" to aiStringProp("给用户看的一句话说明（可选，最多 160 字）"),
                "icon" to aiStringProp("一个 emoji 作为图标（可选，默认 ✨）"),
                "steps" to stepsProp,
                required = listOf("name", "steps"),
            ),
        ),
        NovaTool(
            name = "update_feature",
            description = "【创造模式】修改一个已存在的自造功能。用 id（优先）或 name 定位要改的功能；newName 改名；只传需要变更的字段（description/icon/steps）；steps 会整体替换原步骤。",
            parameters = aiSchema(
                "id" to aiStringProp("要修改的功能 id（与 name 至少提供一个）"),
                "name" to aiStringProp("要修改的功能名称（用于定位；若还要改名请同时用 newName）"),
                "newName" to aiStringProp("新的功能名称（可选）"),
                "description" to aiStringProp("新的说明（可选）"),
                "icon" to aiStringProp("新的 emoji 图标（可选）"),
                "steps" to stepsProp,
            ),
        ),
        NovaTool(
            name = "delete_feature",
            description = "【创造模式】删除一个自造功能（不会删除节点、路由等其它数据）。用 id 或 name 定位；可通过撤销恢复。",
            parameters = aiSchema(
                "id" to aiStringProp("功能 id（与 name 至少提供一个）"),
                "name" to aiStringProp("功能名称"),
            ),
        ),
        NovaTool(
            name = "list_features",
            description = "【创造模式】列出当前所有自造功能（id、名称、说明、图标、步骤与运行次数）。创造或运行前可先调用它。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "run_feature",
            description = "【创造模式】立即运行一个已存在的自造功能（按步骤顺序执行其内部普通工具）。用 id 或 name 定位。步骤失败会返回具体错误。",
            parameters = aiSchema(
                "id" to aiStringProp("功能 id（与 name 至少提供一个）"),
                "name" to aiStringProp("功能名称"),
            ),
        ),
    )
}

private fun buildPluginTools(): List<NovaTool> {
    val codeDoc = "插件源码：一个 HTML 片段（不要写 <html>/<head>/<body>），可包含 <style> 和 <script>。宿主提供深/浅主题 CSS 变量：--bg、--surface、--text、--muted、--accent、--border。脚本里可用：Nova.call(tool, args) 返回 Promise<string>（调用 Nova 已有普通工具并拿到结果字符串），Nova.toast(text) 弹提示，Nova.close() 关闭插件。不能联网加载外部脚本/CDN。请把 UI、交互与错误处理都写在这个片段里。"
    return listOf(
        NovaTool(
            name = "create_plugin",
            description = "【创造模式】用真实代码给 Nova 造一个持久化插件：你编写完整的 HTML/CSS/JavaScript 片段作为源码，Nova 保存它并显示在 AI 页「我的插件」；用户点击后在沙箱 WebView 里渲染独立界面并执行你的代码。适合带界面、带逻辑、计算、批量操作、仪表盘等真正的新功能（与只串联工具步骤的 create_feature 不同）。重启 App 后插件仍存在；脚本抛错/未处理拒绝/渲染崩溃时会被自动停用并记录 lastError。先用 list_plugins 查重。",
            parameters = aiSchema(
                "name" to aiStringProp("插件名称（1-30 字），例如「节点仪表盘」「每日运势+网络检测」"),
                "description" to aiStringProp("给用户看的一句话说明（可选，最多 160 字）"),
                "icon" to aiStringProp("一个 emoji 作为图标（可选，默认 🧩）"),
                "code" to aiStringProp(codeDoc),
                required = listOf("name", "code"),
            ),
        ),
        NovaTool(
            name = "update_plugin",
            description = "【创造模式】修改自造插件源码/名称/说明/图标。定位用 id（优先）或 name（当前名称）；newName 改名。只要传 code 就会替换源码、版本 +1、清除上次错误并重新启用。用户报插件出错时先用 list_plugins 读取 lastError 和原 code，再用本工具修复。",
            parameters = aiSchema(
                "id" to aiStringProp("插件 id（与 name 至少提供一个）"),
                "name" to aiStringProp("插件当前名称（用于定位）"),
                "newName" to aiStringProp("新的插件名称（可选）"),
                "description" to aiStringProp("新的说明（可选）"),
                "icon" to aiStringProp("新的 emoji 图标（可选）"),
                "code" to aiStringProp(codeDoc + "（可选；只传需要改动的字段）"),
            ),
        ),
        NovaTool(
            name = "delete_plugin",
            description = "【创造模式】删除一个自造插件（不会删除其它数据），可通过撤销恢复。用 id 或 name 定位。",
            parameters = aiSchema(
                "id" to aiStringProp("插件 id（与 name 至少提供一个）"),
                "name" to aiStringProp("插件名称"),
            ),
        ),
        NovaTool(
            name = "list_plugins",
            description = "【创造模式】列出所有自造插件，包含 id、名称、说明、图标、是否启用 enabled、版本、lastError（上次自动停用的原因）、运行次数，以及完整源码 code（用于诊断与修复）。",
            parameters = aiSchema(),
        ),
        NovaTool(
            name = "set_plugin_enabled",
            description = "【创造模式】手动启用或停用自造插件。插件被自动停用后，确认已修复可用 update_plugin，或直接 set_plugin_enabled(enabled=true) 让用户再次打开尝试。",
            parameters = aiSchema(
                "id" to aiStringProp("插件 id（与 name 至少提供一个）"),
                "name" to aiStringProp("插件名称"),
                "enabled" to aiBooleanProp("true=启用，false=停用", default = true),
                required = listOf("enabled"),
            ),
        ),
    )
}

// ============================================================================ args

/** Typed access to a JSON object of tool arguments; throws [ToolArgumentException] with Chinese text. */
private class ToolArgs(private val obj: JsonObject) {

    fun string(key: String): String? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: throw ToolArgumentException("参数「$key」应为字符串")
        return p.contentOrNull
    }

    fun boolean(key: String): Boolean? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: throw ToolArgumentException("参数「$key」应为布尔值 true/false")
        p.booleanOrNull?.let { return it }
        return when (p.contentOrNull?.trim()?.lowercase()) {
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off" -> false
            else -> throw ToolArgumentException("参数「$key」应为布尔值 true/false")
        }
    }

    fun int(key: String): Int? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: throw ToolArgumentException("参数「$key」应为整数")
        p.intOrNull?.let { return it }
        return p.contentOrNull?.trim()?.toIntOrNull() ?: throw ToolArgumentException("参数「$key」应为整数")
    }

    fun stringList(key: String): List<String>? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        return when (el) {
            is JsonArray -> el.map { item ->
                when (item) {
                    is JsonNull -> ""
                    is JsonPrimitive -> item.contentOrNull.orEmpty()
                    else -> throw ToolArgumentException("参数「$key」应为字符串数组")
                }
            }

            is JsonPrimitive -> el.contentOrNull.orEmpty().split(',', '，', '\n', '\r').map { it.trim() }
            else -> throw ToolArgumentException("参数「$key」应为字符串数组")
        }
    }
}

private fun aiParseArguments(raw: String): JsonObject {
    val t = raw.trim()
    if (t.isEmpty()) return JsonObject(emptyMap())
    val el = try {
        AiJson.parseToJsonElement(t)
    } catch (e: Exception) {
        throw ToolArgumentException("参数不是有效的 JSON（${aiTruncate(e.message ?: "解析失败", 80)}）")
    }
    return el as? JsonObject
        ?: throw ToolArgumentException("参数必须是 JSON 对象，例如 {\"kind\":\"domain_suffix\",\"value\":\"example.com\"}")
}

// ==================================================================== schema helpers

private fun aiSchema(vararg props: Pair<String, JsonObject>, required: List<String> = emptyList()): JsonObject = buildJsonObject {
    put("type", "object")
    put("properties", buildJsonObject { for ((key, value) in props) put(key, value) })
    if (required.isNotEmpty()) {
        put("required", buildJsonArray { for (name in required) add(JsonPrimitive(name)) })
    }
}

private fun aiStringProp(description: String, enumValues: List<String>? = null, default: String? = null): JsonObject =
    buildJsonObject {
        put("type", "string")
        put("description", description)
        if (enumValues != null) put("enum", buildJsonArray { for (value in enumValues) add(JsonPrimitive(value)) })
        if (default != null) put("default", default)
    }

private fun aiBooleanProp(description: String, default: Boolean? = null): JsonObject = buildJsonObject {
    put("type", "boolean")
    put("description", description)
    if (default != null) put("default", default)
}

private fun aiIntegerProp(description: String, minimum: Int? = null, maximum: Int? = null, default: Int? = null): JsonObject =
    buildJsonObject {
        put("type", "integer")
        put("description", description)
        if (minimum != null) put("minimum", minimum)
        if (maximum != null) put("maximum", maximum)
        if (default != null) put("default", default)
    }

private fun aiStringArrayProp(description: String): JsonObject = buildJsonObject {
    put("type", "array")
    put("description", description)
    put("items", buildJsonObject { put("type", "string") })
}

// ==================================================================== validation

private fun aiOutboundText(outbound: String): String = if (outbound == "direct") "直连(direct)" else "代理(proxy)"

private fun aiSplitValues(raw: String): List<String> =
    raw.split(',', '，', '\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }

/** Validates a route rule's kind + value; mirrors what ConfigBuilder will actually emit. */
private fun aiValidateRouteValue(kind: String, value: String) {
    if (kind == "ip_is_private") return
    val items = aiSplitValues(value)
    if (items.isEmpty()) throw ToolArgumentException("规则类型 $kind 需要提供非空的 value（匹配内容）")
    when (kind) {
        "port" -> {
            for (item in items) {
                if (aiParsePortNumber(item) == null) {
                    throw ToolArgumentException("port 类型的每个取值必须是 1-65535 的端口号，无效值：$item")
                }
            }
        }

        "port_range" -> {
            for (item in items) {
                if (!aiIsValidPortRange(item)) {
                    throw ToolArgumentException("port_range 取值格式应为 start:end（如 1000:2000）、:end 或 start:，无效值：$item")
                }
            }
        }

        "protocol" -> {
            val invalid = items.filter { it.lowercase() !in AI_ROUTE_PROTOCOLS }
            if (invalid.isNotEmpty()) {
                throw ToolArgumentException("protocol 只支持 ${AI_ROUTE_PROTOCOLS.joinToString("/")}，无效值：${invalid.joinToString("、")}")
            }
        }

        "network" -> {
            val invalid = items.filter { it.lowercase() !in AI_ROUTE_NETWORKS }
            if (invalid.isNotEmpty()) {
                throw ToolArgumentException("network 只支持 tcp/udp/icmp，无效值：${invalid.joinToString("、")}")
            }
        }

        "domain_regex", "package_name_regex" -> {
            for (item in items) aiValidateRegex(item)
        }

        "ip_cidr" -> {
            val invalid = items.filterNot { aiIsValidCidr(it) }
            if (invalid.isNotEmpty()) {
                throw ToolArgumentException("ip_cidr 取值必须是合法的 IPv4/IPv6 地址或 CIDR 网段（如 10.0.0.0/8、2001:db8::/32），无效值：${invalid.take(3).joinToString("、")}")
            }
        }

        else -> Unit
    }
}

private fun aiValidateRegex(pattern: String) {
    if (pattern.isEmpty()) throw ToolArgumentException("正则表达式不能为空")
    if (pattern.contains("(?=") || pattern.contains("(?!") || pattern.contains("(?<=") || pattern.contains("(?<!")) {
        throw ToolArgumentException("正则不支持环视（(?=、(?!、(?<=、(?<!）：$pattern")
    }
    if (Regex("""\\[1-9]""").containsMatchIn(pattern)) {
        throw ToolArgumentException("正则不支持反向引用（\\1 等）：$pattern")
    }
    try {
        Regex(pattern)
    } catch (e: Exception) {
        throw ToolArgumentException("正则表达式语法错误：$pattern（${aiTruncate(e.message ?: "无法编译", 80)}）")
    }
}

private fun aiParsePortNumber(raw: String): Int? {
    val t = raw.trim()
    if (t.isEmpty() || t.length > 5 || !t.all { it in '0'..'9' }) return null
    val v = t.toIntOrNull() ?: return null
    return if (v in 1..65535) v else null
}

private fun aiIsValidPortRange(raw: String): Boolean {
    val t = raw.trim()
    if (t.isEmpty()) return false
    val sep = t.indexOfFirst { it == ':' || it == '-' }
    if (sep < 0) return aiParsePortNumber(t) != null
    val startText = t.substring(0, sep).trim()
    val endText = t.substring(sep + 1).trim()
    if (startText.contains(':') || startText.contains('-') || endText.contains(':') || endText.contains('-')) return false
    if (startText.isEmpty() && endText.isEmpty()) return false
    val start = if (startText.isEmpty()) 1 else aiParsePortNumber(startText) ?: return false
    val end = if (endText.isEmpty()) 65535 else aiParsePortNumber(endText) ?: return false
    return start <= end
}

private fun aiIsValidCidr(entry: String): Boolean {
    val e = entry.trim()
    if (e.isEmpty()) return false
    val slash = e.indexOf('/')
    if (slash < 0) return aiIsValidIpv4(e) || aiIsValidIpv6(e)
    if (e.indexOf('/', slash + 1) >= 0) return false
    val addr = e.substring(0, slash)
    val prefixText = e.substring(slash + 1)
    if (prefixText.isEmpty() || !prefixText.all { it in '0'..'9' }) return false
    val prefix = prefixText.toIntOrNull() ?: return false
    return when {
        aiIsValidIpv4(addr) -> prefix in 0..32
        aiIsValidIpv6(addr) -> prefix in 0..128
        else -> false
    }
}

private fun aiIsValidIpv4(text: String): Boolean {
    val parts = text.split('.')
    if (parts.size != 4) return false
    for (p in parts) {
        if (p.isEmpty() || p.length > 3) return false
        if (!p.all { it in '0'..'9' }) return false
        if (p.length > 1 && p[0] == '0') return false
        val v = p.toIntOrNull() ?: return false
        if (v !in 0..255) return false
    }
    return true
}

private fun aiIsValidIpv6(text: String): Boolean {
    if (text.length < 2 || !text.contains(':')) return false
    if (text.contains('%') || text.contains(' ') || text.contains('/')) return false
    val doubleColon = text.indexOf("::")
    if (doubleColon >= 0) {
        if (text.indexOf("::", doubleColon + 1) >= 0) return false
        val left = aiCountIpv6Groups(text.substring(0, doubleColon)) ?: return false
        val right = aiCountIpv6Groups(text.substring(doubleColon + 2)) ?: return false
        return left + right < 8
    }
    return aiCountIpv6Groups(text) == 8
}

private fun aiCountIpv6Groups(part: String): Int? {
    if (part.isEmpty()) return 0
    val tokens = part.split(':')
    var count = 0
    for ((index, token) in tokens.withIndex()) {
        if (token.isEmpty()) return null
        if (index == tokens.lastIndex && token.contains('.')) {
            if (!aiIsValidIpv4(token)) return null
            count += 2
        } else {
            if (token.length !in 1..4) return null
            if (!token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            count += 1
        }
    }
    return count
}
