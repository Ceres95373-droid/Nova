package com.nova.toolbox.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

@Serializable
data class Profile(
    val id: String = newId(),
    val name: String,
    val type: String,
    val server: String = "",
    val port: Int = 0,
    /** sing-box outbound object (without tag). Built when importing a share link. */
    val outboundJson: String,
    val shareLink: String = "",
    val subscriptionId: String? = null,
    val group: String = "默认",
    val latencyMs: Int? = null,
    /** Result of a real HTTP latency test through the VPN tunnel (works for UDP/QUIC nodes too). */
    val realPingMs: Int? = null,
    /** Last measured real download / upload speed while connected through this node. */
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class Subscription(
    val id: String = newId(),
    val name: String,
    val url: String,
    val autoUpdate: Boolean = true,
    val userAgent: String = "Nova/1.0",
    val lastUpdated: Long = 0L,
    val lastError: String = "",
    val profileCount: Int = 0,
)

@Serializable
data class RouteRule(
    val id: String = newId(),
    val name: String = "",
    /** domain_suffix | domain_keyword | domain | domain_regex | ip_cidr | ip_is_private | port | port_range | package_name | package_name_regex | process_name | protocol | network | rule_set */
    val kind: String = "domain_suffix",
    val value: String = "",
    /** route | reject */
    val action: String = "route",
    /** proxy | direct */
    val outbound: String = "proxy",
    val enabled: Boolean = true,
)

@Serializable
data class DnsServer(
    val tag: String,
    /** local | udp | tcp | tls | https | quic | fakeip */
    val type: String = "local",
    val server: String = "",
    val serverPort: Int = 0,
    val path: String = "",
    val detour: String = "",
    val domainResolver: String = "",
    val tlsServerName: String = "",
    val insecure: Boolean = false,
)

@Serializable
data class DnsRule(
    val id: String = newId(),
    val name: String = "",
    /** domain_suffix | domain_keyword | domain | domain_regex */
    val kind: String = "domain_suffix",
    val value: String = "",
    val server: String = "dns_local",
    val enabled: Boolean = true,
)

@Serializable
data class DnsSettings(
    val servers: List<DnsServer> = defaultDnsServers(),
    val final: String = "dns_local",
    /** prefer_ipv4 | prefer_ipv6 | ipv4_only | ipv6_only */
    val strategy: String = "prefer_ipv4",
    val disableCache: Boolean = false,
    val independentCache: Boolean = true,
    val rules: List<DnsRule> = emptyList(),
)

@Serializable
data class AppSettings(
    /** rule | global | direct */
    val mode: String = "rule",
    val activeProfileId: String? = null,
    val rules: List<RouteRule> = defaultRouteRules(),
    /** proxy | direct — used in rule mode */
    val finalOutbound: String = "proxy",
    val dns: DnsSettings = DnsSettings(),
    val ipv6: Boolean = false,
    val allowBypass: Boolean = false,
    val perAppMode: String = "off",
    val perAppPackages: List<String> = emptyList(),
    val sniff: Boolean = true,
    val strictRoute: Boolean = false,
    val mtu: Int = 9000,
    val logLevel: String = "info",
    /** URL used by the speed-test ping stage and as default target of AI test_connection. */
    val testUrl: String = "https://www.gstatic.com/generate_204",
    /** UI language code: zh-CN (default), zh-TW, en, fr, ja, ko, ru, fa, ar, es. */
    val language: String = "zh-CN",
    /** Try to start the VPN automatically after device boot (needs previously granted VPN consent). */
    val autoConnect: Boolean = false,
    /** Hold a partial WakeLock while the VPN is running. */
    val keepCpuAwake: Boolean = true,
    /** Mark the VPN network as metered for the system. */
    val metered: Boolean = false,
    /** Hide Nova from the recent-apps list. */
    val hideFromRecents: Boolean = false,
    /** Reload the core when the underlying network changes. */
    val resetOutboundOnNetworkChange: Boolean = true,
    /** Reload the core when the screen turns on. */
    val resetOutboundOnScreenWake: Boolean = true,
)

@Serializable
data class AiProvider(
    val id: String,
    val name: String,
    /** openai (OpenAI-compatible) | anthropic | gemini */
    val kind: String = "openai",
    val baseUrl: String,
    val apiKey: String = "",
    val model: String,
)

@Serializable
data class AiSettings(
    val providers: List<AiProvider> = defaultAiProviders(),
    val activeId: String = "deepseek",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val temperature: Double = 0.3,
    /** auto | off | low | medium | high — mapped to each provider's native reasoning controls. */
    val reasoningLevel: String = "off",
    /** "standard" = normal assistant; "creative" = also gets the self-extension tools. */
    val chatMode: String = "standard",
    /** User collapsed the large onboarding hint boxes in creative mode's 「我的创造 / 我的插件」. */
    val creativeTipsDismissed: Boolean = false,
    /** Custom avatar for the AI assistant ("file:/abs/path"); empty = built-in sparkle avatar. */
    val avatar: String = "",
    /** Optional user-defined ordering of models, keyed by provider id. */
    val modelOrder: Map<String, List<String>> = emptyMap(),
    /** 0 = pre-v1.3 default provider list; 1 = v1.3 catalog; 2 = Dec 2026 catalog + custom provider last. */
    val catalogVersion: Int = 0,
    /** 0 = pre-v1.3 system prompt; 3 = current default prompt. */
    val promptVersion: Int = 0,
)

@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String = "{}",
)

@Serializable
data class ChatMessage(
    val id: String = newId(),
    /** user | assistant | tool */
    val role: String,
    val content: String = "",
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val error: Boolean = false,
    /** Provider-native assistant blocks needed to replay the turn (e.g. Anthropic thinking signatures). */
    val rawContent: String = "",
    /** OpenAI-compatible reasoning text (DeepSeek reasoning_content) that must be replayed with tools. */
    val reasoningContent: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** One persistent conversation. Nova keeps many; the active one is shown in the chat screen. */
@Serializable
data class ChatSession(
    val id: String = newId(),
    val title: String = "新对话",
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
data class SnapshotRecord(
    val label: String,
    val createdAt: Long,
    val dataJson: String,
    /** Groups all automatic snapshots created during one AI user turn. */
    val turnId: String = "",
)

/**
 * Per-page look & feel overrides. Empty color strings mean "inherit the theme";
 * colors are stored as #RRGGBB hex strings so the AI tools can edit them as text.
 */
@Serializable
data class PageStyle(
    /** Page background color. */
    val background: String = "",
    /** Primary rectangle/card color. */
    val card: String = "",
    /** Secondary rectangle (tinted cards, sub cards) color. */
    val cardAlt: String = "",
    /** Accent color for buttons, highlights and selected pills. */
    val accent: String = "",
    /** Strong / hero rectangle color (should stay dark for white text). */
    val hero: String = "",
    /** Optional uploaded image for the primary / secondary / hero rectangles ("file:/abs/path"). */
    val cardImage: String = "",
    val cardAltImage: String = "",
    val heroImage: String = "",
    /** "" / builtin gradient id (aurora, sunset, mint, night, paper, grid) / "file:/abs/path". */
    val backgroundImage: String = "",
    /** 0f..0.85f dark veil over the background image/gradient. */
    val backgroundDim: Float = 0.25f,
    /** compact | cozy | spacious */
    val density: String = "cozy",
)

@Serializable
data class AppearanceSettings(
    /** system | light | dark */
    val mode: String = "system",
    /** caramel (original cream) or a NovaPaletteSeeds id, or custom. */
    val paletteId: String = "caramel",
    /** #RRGGBB accent used when paletteId == "custom". */
    val customAccent: String = "",
    /** Rotate through the Chrome-style color swatches once per day. */
    val dailyRefresh: Boolean = false,
    /** Page id -> overrides: home, nodes, routing, ai, settings. */
    val pages: Map<String, PageStyle> = emptyMap(),
    /** In-app brand shown on the home & AI headers. Launcher label is unchanged on Android. */
    val brandName: String = "Nova",
    /** Uploaded in-app brand icon ("file:/abs/path"); also used for the optional pinned home-screen shortcut. */
    val brandIcon: String = "",
    )

@Serializable
data class NovaData(
    val profiles: List<Profile> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val ai: AiSettings = AiSettings(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    /** User-facing features designed by Nova AI in 创造模式 (persisted declarative macros). */
    val features: List<NovaFeature> = emptyList(),
    /** Code-driven plugins written by Nova AI in 创造模式: HTML/CSS/JS fragments run in a sandboxed WebView. */
    val plugins: List<NovaPlugin> = emptyList(),
    )

    /** One executable step of a self-made feature: an existing tool name plus its JSON arguments. */
    @Serializable
    data class FeatureStep(
        val tool: String,
        val arguments: String = "{}",
    )

    /**
     * A persistent feature built by Nova AI in creative mode. It is intentionally declarative
     * (an ordered list of existing Nova tools) so it cannot escape the app sandbox or run
     * arbitrary code; it shows up as a runnable card in the AI page's 「我的创造」 strip.
     */
    @Serializable
    data class NovaFeature(
        val id: String,
        val name: String,
        val description: String = "",
        val icon: String = "✨",
        val steps: List<FeatureStep> = emptyList(),
        val createdAt: Long = System.currentTimeMillis(),
        val runCount: Int = 0,
        val lastRunAt: Long? = null,
    )

    /**
     * A plugin is an AI-written HTML/CSS/JS fragment that renders its own UI inside Nova's
     * sandboxed plugin WebView and talks to Nova only through the `Nova.call(tool,args)` bridge
     * (ordinary tools only). Source and health state persist across app restarts; a load/runtime
     * error or WebView renderer crash disables the plugin automatically until fixed or re-enabled.
     */
    @Serializable
    data class NovaPlugin(
        val id: String,
        val name: String,
        val description: String = "",
        val icon: String = "🧩",
        val code: String = "",
        val enabled: Boolean = true,
        val version: Int = 1,
        val createdAt: Long = System.currentTimeMillis(),
        val updatedAt: Long = System.currentTimeMillis(),
        val lastError: String? = null,
        val runCount: Int = 0,
        val lastRunAt: Long? = null,
    )

const val AI_PROMPT_VERSION = 3
const val AI_CATALOG_VERSION = 4
const val LEGACY_PROMPT_PREFIX = "你是 Nova（一个 Android 代理工具箱）内置的 AI 网络管家。"

const val DEFAULT_SYSTEM_PROMPT = """你是 Nova（一个 Android 代理工具箱）内置的 AI 网络管家。你可以调用工具读取并直接修改 Nova 的节点选择、路由模式、路由规则、DNS、应用分流、连接设置，并能启动、停止或重载 VPN。

工作要求：
1. 修改前先用工具读取当前状态，不要假设配置内容；修改后再读取确认结果。用户没有指定细节时保持最小改动，不要擅自大改路由或 DNS 来“顺手优化”。
2. 诊断网络问题：先 get_state 和 get_engine_logs；VPN 已连接时可以用 test_connection 检查真实连通性。节点列表里的“需连接测速”表示该节点是 Hysteria2/TUIC 等 UDP 协议，TCP 延迟探测不适用，并不代表节点不可用，不要因此断定节点坏了。切换节点用 list_profiles + select_profile，然后 start_vpn 或让它自动重载。
3. 如果之前的修改没有解决问题，不要继续叠加规则：用 undo_last_ai_change 撤销上一轮 AI 的全部修改；需要恢复到你第一次让 AI 修改之前，用 undo_all_ai_changes；只想恢复默认网络设置（规则模式、默认分流规则、本地 DNS、关闭应用分流）用 reset_network_settings。操作后读取状态确认并如实告知用户。
4. Nova 在 VPN 运行时会在约 0.5 秒内自动热重载设置，不需要每次都调用 reload_engine；只有需要立即强制重载时才调用。重载失败或连接异常时查看 get_engine_logs。
5. 用户想换主题、配色、页面背景/图片、卡片（矩形）颜色或页面排版时，使用 get_appearance、set_theme_mode、set_color_palette、update_page_style、update_page_layout、reset_appearance；想改应用内名称用 set_brand_name。外观修改不需要重载 VPN，上传图片仍需用户自己在界面选择。
6. 用用户的语言回答，简洁说明改了什么、为什么、结果如何；失败时给出具体错误和下一步。不要复述节点密码、UUID、API Key 等敏感值。只使用提供的工具，不要编造工具或结果。"""

fun defaultDnsServers(): List<DnsServer> = listOf(
    DnsServer(tag = "dns_local", type = "local"),
)

fun defaultRouteRules(): List<RouteRule> = listOf(
    RouteRule(
        id = "preset-lan-v4",
        name = "局域网 IPv4 直连",
        kind = "ip_cidr",
        value = "10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16, 127.0.0.0/8, 100.64.0.0/10, 169.254.0.0/16",
        outbound = "direct",
    ),
    RouteRule(
        id = "preset-lan-v6",
        name = "局域网 IPv6 直连",
        kind = "ip_cidr",
        value = "::1/128, fc00::/7, fe80::/10",
        outbound = "direct",
    ),
    RouteRule(
        id = "preset-local-domain",
        name = "本地域名直连",
        kind = "domain_suffix",
        value = "local, localhost, lan",
        outbound = "direct",
    ),
)

fun defaultAiProviders(): List<AiProvider> = listOf(
    AiProvider(
        id = "deepseek",
        name = "DeepSeek",
        kind = "openai",
        baseUrl = "https://api.deepseek.com",
        model = "deepseek-flash",
    ),
    AiProvider(
        id = "openai",
        name = "OpenAI",
        kind = "openai",
        baseUrl = "https://api.openai.com/v1",
        model = "gpt-6.3-astra",
    ),
    AiProvider(
        id = "anthropic",
        name = "Anthropic",
        kind = "anthropic",
        baseUrl = "https://api.anthropic.com",
        model = "claude-sonnet-5-5",
    ),
    AiProvider(
        id = "gemini",
        name = "Gemini",
        kind = "gemini",
        baseUrl = "https://generativelanguage.googleapis.com",
        model = "gemini-4-neon",
    ),
    AiProvider(
        id = "xai",
        name = "xAI Grok",
        baseUrl = "https://api.x.ai/v1",
        model = "grok-4.7",
    ),
    AiProvider(
        id = "moonshot",
        name = "Kimi 月之暗面",
        baseUrl = "https://api.moonshot.cn/v1",
        model = "kimi-k3.1-pro",
    ),
    AiProvider(
        id = "qwen",
        name = "通义千问 Qwen",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        model = "qwen4-max",
    ),
    AiProvider(
        id = "zhipu",
        name = "智谱 GLM",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        model = "glm-5.4",
    ),
    AiProvider(
        id = "minimax",
        name = "MiniMax",
        baseUrl = "https://api.minimaxi.com/v1",
        model = "MiniMax-M4",
    ),
    AiProvider(
        id = "doubao",
        name = "豆包 火山方舟",
        baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        model = "doubao-seed-2-2-turbo-261215",
    ),
    AiProvider(
        id = "baidu",
        name = "文心一言 千帆",
        baseUrl = "https://qianfan.baidubce.com/v2",
        model = "ernie-5.5-flash-preview",
    ),
    AiProvider(
        id = "hunyuan",
        name = "腾讯混元",
        baseUrl = "https://api.hunyuan.cloud.tencent.com/v1",
        model = "hy4-flash",
    ),
    AiProvider(
        id = "spark",
        name = "讯飞星火",
        baseUrl = "https://spark-api-open.xf-yun.com/v1",
        model = "spark-x2.5",
    ),
    AiProvider(
        id = "stepfun",
        name = "阶跃星辰 StepFun",
        baseUrl = "https://api.stepfun.com/v1",
        model = "step-5",
    ),
    AiProvider(
        id = "yi",
        name = "零一万物 Yi",
        baseUrl = "https://api.lingyiwanwu.com/v1",
        model = "yi-lightning",
    ),
    AiProvider(
        id = "siliconflow",
        name = "硅基流动 SiliconFlow",
        baseUrl = "https://api.siliconflow.cn/v1",
        model = "deepseek-ai/DeepSeek-V4.1-Flash-1214",
    ),
    AiProvider(
        id = "openrouter",
        name = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        model = "openai/gpt-6.3-astra",
    ),
    AiProvider(
        id = "groq",
        name = "Groq",
        baseUrl = "https://api.groq.com/openai/v1",
        model = "llama-3.3-70b-versatile",
    ),
    AiProvider(
        id = "mistral",
        name = "Mistral AI",
        baseUrl = "https://api.mistral.ai/v1",
        model = "mistral-large-3",
    ),
    AiProvider(
        id = "together",
        name = "Together AI",
        baseUrl = "https://api.together.xyz/v1",
        model = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
    ),
    AiProvider(
        id = "fireworks",
        name = "Fireworks AI",
        baseUrl = "https://api.fireworks.ai/inference/v1",
        model = "accounts/fireworks/models/deepseek-v4p1-flash",
    ),
    AiProvider(
        id = "perplexity",
        name = "Perplexity",
        baseUrl = "https://api.perplexity.ai",
        model = "sonar-pro",
    ),
    AiProvider(
        id = "nvidia",
        name = "NVIDIA NIM",
        baseUrl = "https://integrate.api.nvidia.com/v1",
        model = "deepseek-ai/deepseek-r1",
    ),
    AiProvider(
        id = "ollama",
        name = "Ollama 本地",
        baseUrl = "http://127.0.0.1:11434/v1",
        model = "qwen3",
    ),
    AiProvider(
        id = "lmstudio",
        name = "LM Studio 本地",
        baseUrl = "http://127.0.0.1:1234/v1",
        model = "local-model",
    ),
    AiProvider(
        id = "custom",
        name = "自定义 (OpenAI 兼容)",
        kind = "openai",
        baseUrl = "https://api.example.com/v1",
        model = "",
    ),
)

fun AiSettings.activeProvider(): AiProvider? =
    providers.firstOrNull { it.id == activeId } ?: providers.firstOrNull()

fun protocolLabel(type: String): String = when (type) {
    "shadowsocks" -> "Shadowsocks"
    "vmess" -> "VMess"
    "vless" -> "VLESS"
    "trojan" -> "Trojan"
    "hysteria2" -> "Hysteria2"
    "tuic" -> "TUIC"
    "wireguard" -> "WireGuard"
    "socks" -> "SOCKS"
    "http" -> "HTTP"
    "ssh" -> "SSH"
    "anytls" -> "AnyTLS"
    else -> type.replaceFirstChar { it.uppercase() }
}

fun routeKindLabel(kind: String): String = when (kind) {
    "domain_suffix" -> "域名后缀"
    "domain_keyword" -> "域名关键词"
    "domain" -> "完整域名"
    "domain_regex" -> "域名正则"
    "ip_cidr" -> "IP 段"
    "ip_is_private" -> "私有 IP"
    "port" -> "端口"
    "port_range" -> "端口范围"
    "package_name" -> "应用包名"
    "package_name_regex" -> "包名正则"
    "process_name" -> "进程名"
    "protocol" -> "协议嗅探"
    "network" -> "网络类型"
    "rule_set" -> "规则集"
    else -> kind
}

fun actionLabel(rule: RouteRule): String = if (rule.action == "reject") "拒绝" else when (rule.outbound) {
    "direct" -> "直连"
    "proxy" -> "代理"
    else -> rule.outbound
}

fun modeLabel(mode: String): String = when (mode) {
    "global" -> "全局"
    "direct" -> "直连"
    else -> "规则"
}

fun bytesLabel(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

fun speedLabel(bytesPerSecond: Long): String {
    if (bytesPerSecond < 1024) return "$bytesPerSecond B/s"
    val kb = bytesPerSecond / 1024.0
    if (kb < 1024) return String.format("%.1f KB/s", kb)
    return String.format("%.2f MB/s", kb / 1024.0)
}
