package com.nova.toolbox

import com.nova.toolbox.data.AppSettings
import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.ChatMessage
import com.nova.toolbox.data.ToolCall
import com.nova.toolbox.data.defaultAiProviders
import com.nova.toolbox.data.isUdpOnlyProtocol
import com.nova.toolbox.data.modelListFor
import com.nova.toolbox.data.reasoningLevelLabel
import com.nova.toolbox.data.supportsAnthropicThinking
import com.nova.toolbox.data.supportsOpenAiReasoningEffort
import com.nova.toolbox.data.supportsAnthropicAdaptiveEffort
import com.nova.toolbox.data.geminiUsesThinkingLevel
import com.nova.toolbox.data.openAiSupportsNoEffort
import com.nova.toolbox.data.MODEL_CATALOG
import com.nova.toolbox.data.LEGACY_DEFAULT_MODELS
import com.nova.toolbox.data.AppearanceSettings
import com.nova.toolbox.data.DnsRule
import com.nova.toolbox.data.DnsServer
import com.nova.toolbox.data.DnsSettings
import com.nova.toolbox.data.NovaData
import com.nova.toolbox.data.PageStyle
import com.nova.toolbox.data.Profile
import com.nova.toolbox.data.RouteRule
import com.nova.toolbox.data.newId
import com.nova.toolbox.engine.ConfigBuilder
import com.nova.toolbox.net.ShareLinkParser
import com.nova.toolbox.net.SubscriptionImport
import com.nova.toolbox.ai.editUserMessageForRegeneration
import com.nova.toolbox.ai.historyForRegenerate
import com.nova.toolbox.ai.regeneratableAssistantId
import com.nova.toolbox.ui.theme.resolvePageAppearance
import com.nova.toolbox.ui.components.RegionFlags
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class CoreTest {

    private val base64 = Base64.getEncoder()

    private fun link(prefix: String, body: String): String =
        prefix + base64.encodeToString(body.toByteArray())

    @Test
    fun parseShadowsocksSip002() {
        val link = "ss://" + base64.encodeToString("aes-128-gcm:nova-test-pass".toByteArray()) +
            "@10.0.2.2:18388#Local%20Test"
        val result = ShareLinkParser.parse(link)
        assertTrue("errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(1, result.profiles.size)
        val p = result.profiles[0]
        assertEquals("shadowsocks", p.type)
        assertEquals("10.0.2.2", p.server)
        assertEquals(18388, p.port)
        assertEquals("Local Test", p.name)
        val out = Json.parseToJsonElement(p.outboundJson).jsonObject
        assertEquals("shadowsocks", out["type"]!!.jsonPrimitive.content)
        assertEquals("aes-128-gcm", out["method"]!!.jsonPrimitive.content)
        assertEquals("nova-test-pass", out["password"]!!.jsonPrimitive.content)
        assertEquals(18388, out["server_port"]!!.jsonPrimitive.int)
    }

    @Test
    fun parseAllProtocols() {
        val vmessJson = """{"v":"2","ps":"VMess-WS","add":"example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example.com","path":"/ws","tls":"tls","sni":"cdn.example.com","alpn":"h2,http/1.1","fp":"chrome"}"""
        val vmess = "vmess://" + base64.encodeToString(vmessJson.toByteArray())
        val vless = "vless://11111111-2222-3333-4444-555555555555@example.com:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG&sid=abcd&type=tcp#Vless-Reality"
        val trojan = "trojan://pass%40word@example.com:443?security=tls&sni=example.com&type=ws&host=example.com&path=%2Fws#Trojan-WS"
        val hy2 = "hysteria2://hy2pass@example.com:8443?insecure=1&sni=example.com&obfs=salamander&obfs-password=obfspass#HY2"
        val tuic = "tuic://11111111-2222-3333-4444-555555555555:tuicpass@example.com:443?congestion_control=bbr&udp_relay_mode=native&alpn=h3&sni=example.com#TUIC"
        val socks = "socks5://user:pass@127.0.0.1:1080#SOCKS"
        val result = ShareLinkParser.parse(listOf(vmess, vless, trojan, hy2, tuic, socks).joinToString("\n"))
        assertTrue("errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(6, result.profiles.size)
        val byType = result.profiles.associateBy { it.type }
        assertEquals(setOf("vmess", "vless", "trojan", "hysteria2", "tuic", "socks"), byType.keys)

        val v = byType.getValue("vmess")
        assertEquals("VMess-WS", v.name)
        val vo = Json.parseToJsonElement(v.outboundJson).jsonObject
        assertEquals("ws", vo["transport"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("tls", vo["tls"]!!.jsonObject.let { if (it["enabled"]!!.jsonPrimitive.content == "true") "tls" else "none" })

        val vl = Json.parseToJsonElement(byType.getValue("vless").outboundJson).jsonObject
        assertEquals("xtls-rprx-vision", vl["flow"]!!.jsonPrimitive.content)
        val reality = vl["tls"]!!.jsonObject["reality"]!!.jsonObject
        assertEquals("true", reality["enabled"]!!.jsonPrimitive.content)
        assertEquals("abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG", reality["public_key"]!!.jsonPrimitive.content)
        assertEquals("abcd", reality["short_id"]!!.jsonPrimitive.content)

        val tr = Json.parseToJsonElement(byType.getValue("trojan").outboundJson).jsonObject
        assertEquals("pass@word", tr["password"]!!.jsonPrimitive.content)
        assertEquals("ws", tr["transport"]!!.jsonObject["type"]!!.jsonPrimitive.content)

        val hy = Json.parseToJsonElement(byType.getValue("hysteria2").outboundJson).jsonObject
        assertEquals("hy2pass", hy["password"]!!.jsonPrimitive.content)
        assertEquals("salamander", hy["obfs"]!!.jsonObject["type"]!!.jsonPrimitive.content)

        val tu = Json.parseToJsonElement(byType.getValue("tuic").outboundJson).jsonObject
        assertEquals("tuicpass", tu["password"]!!.jsonPrimitive.content)
        assertEquals("bbr", tu["congestion_control"]!!.jsonPrimitive.content)

        val so = Json.parseToJsonElement(byType.getValue("socks").outboundJson).jsonObject
        assertEquals("user", so["username"]!!.jsonPrimitive.content)
        assertEquals("pass", so["password"]!!.jsonPrimitive.content)
    }

    @Test
    fun parseBase64SubscriptionAndDeterministicIds() {
        val l1 = "socks5://user:pass@127.0.0.1:1080#A"
        val l2 = "http://user:pass@example.com:8080#B"
        val payload = base64.encodeToString("$l1\n$l2\n".toByteArray())
        val r1 = ShareLinkParser.parse(payload, subscriptionId = "sub-1")
        assertTrue("errors: ${r1.errors}", r1.errors.isEmpty())
        assertEquals(2, r1.profiles.size)
        assertTrue(r1.profiles.all { it.id.startsWith("sub-") })
        val r2 = ShareLinkParser.parse(payload, subscriptionId = "sub-1")
        assertEquals(r1.profiles.map { it.id }, r2.profiles.map { it.id })
        assertTrue(r1.profiles.all { it.subscriptionId == "sub-1" })
    }

    private fun writeConfig(name: String, data: NovaData): JsonObject {
        val text = ConfigBuilder.build(data)
        val dir = File(File(System.getProperty("user.dir") ?: "."), "build/test-configs")
        dir.mkdirs()
        File(dir, name).writeText(text)
        return Json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun buildConfigsForSingBoxCheck() {
        val ss = ShareLinkParser.parse(
            "ss://" + base64.encodeToString("aes-128-gcm:nova-test-pass".toByteArray()) + "@10.0.2.2:18388#Local%20Test",
        ).profiles.first()
        val vless = ShareLinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@example.com:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG&sid=abcd&type=tcp#Vless-Reality",
        ).profiles.first()
        val trojan = ShareLinkParser.parse(
            "trojan://pass%40word@example.com:443?security=tls&sni=example.com&type=ws&host=example.com&path=%2Fws#Trojan-WS",
        ).profiles.first()

        // 1. Minimal shadowsocks config (default settings).
        val data1 = NovaData(
            profiles = listOf(ss),
            settings = AppSettings(activeProfileId = ss.id),
        )
        val c1 = writeConfig("config-ss.json", data1)
        assertEquals("proxy", c1["route"]!!.jsonObject["final"]!!.jsonPrimitive.content)
        assertEquals("proxy", c1["outbounds"]!!.jsonArray[0].jsonObject["tag"]!!.jsonPrimitive.content)
        assertEquals("shadowsocks", c1["outbounds"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content)
        val tun = c1["inbounds"]!!.jsonArray[0].jsonObject
        assertEquals("tun", tun["type"]!!.jsonPrimitive.content)
        assertEquals(1, tun["address"]!!.jsonArray.size)

        // 2. VLESS + DoH DNS + routing rules + ipv6.
        val dns = DnsSettings(
            servers = listOf(
                DnsServer(tag = "dns_local", type = "local"),
                DnsServer(tag = "dns_google", type = "https", server = "dns.google", tlsServerName = "dns.google", detour = "proxy"),
                DnsServer(tag = "dns_fakeip", type = "fakeip"),
            ),
            final = "dns_google",
            strategy = "prefer_ipv4",
            rules = listOf(DnsRule(kind = "domain_suffix", value = "google.com", server = "dns_google")),
        )
        val rules = listOf(
            RouteRule(id = "r1", name = "Google", kind = "domain_suffix", value = "google.com, youtube.com", outbound = "proxy"),
            RouteRule(id = "r2", name = "Ads", kind = "domain_keyword", value = "ads", action = "reject"),
            RouteRule(id = "r3", name = "Lan", kind = "ip_is_private", outbound = "direct"),
            RouteRule(id = "r4", name = "App", kind = "package_name", value = "com.example.app", outbound = "proxy"),
        )
        val settings2 = AppSettings(
            activeProfileId = vless.id,
            mode = "rule",
            finalOutbound = "direct",
            rules = rules,
            dns = dns,
            ipv6 = true,
            sniff = true,
            strictRoute = true,
        )
        val c2 = writeConfig("config-vless.json", NovaData(profiles = listOf(vless), settings = settings2))
        assertEquals(2, c2["inbounds"]!!.jsonArray[0].jsonObject["address"]!!.jsonArray.size)
        assertEquals("direct", c2["route"]!!.jsonObject["final"]!!.jsonPrimitive.content)
        assertEquals(5, c2["route"]!!.jsonObject["rules"]!!.jsonArray.size) // sniff + 4 user rules
        assertEquals("reject", c2["route"]!!.jsonObject["rules"]!!.jsonArray[2].jsonObject["action"]!!.jsonPrimitive.content)
        assertEquals("dns_google", c2["dns"]!!.jsonObject["final"]!!.jsonPrimitive.content)
        assertEquals(3, c2["dns"]!!.jsonObject["servers"]!!.jsonArray.size)

        // 3. Trojan global mode, ipv6 off, all user rules ignored.
        val settings3 = AppSettings(
            activeProfileId = trojan.id,
            mode = "global",
            rules = rules,
            ipv6 = false,
        )
        val c3 = writeConfig("config-trojan-global.json", NovaData(profiles = listOf(trojan), settings = settings3))
        assertEquals("proxy", c3["route"]!!.jsonObject["final"]!!.jsonPrimitive.content)
        assertEquals(1, c3["route"]!!.jsonObject["rules"]!!.jsonArray.size) // only sniff

        // 4. Direct mode.
        val c4 = writeConfig(
            "config-direct.json",
            NovaData(profiles = listOf(trojan), settings = AppSettings(activeProfileId = trojan.id, mode = "direct")),
        )
        assertEquals("direct", c4["route"]!!.jsonObject["final"]!!.jsonPrimitive.content)

        // 5. DNS servers saved by older UI/AI versions with detour=direct must not emit a detour
        //    to the empty direct outbound (sing-box: "detour to an empty direct outbound makes no sense").
        val dnsAli = DnsSettings(
            servers = listOf(
                DnsServer(tag = "dns_local", type = "local"),
                DnsServer(tag = "dns_ali", type = "udp", server = "223.5.5.5", detour = "direct"),
                DnsServer(tag = "dns_doh", type = "https", server = "dns.google", detour = "proxy"),
            ),
            final = "dns_ali",
            rules = listOf(DnsRule(kind = "domain_suffix", value = "cn", server = "dns_ali")),
        )
        val c5 = writeConfig(
            "config-dns-direct-detour.json",
            NovaData(profiles = listOf(ss), settings = AppSettings(activeProfileId = ss.id, dns = dnsAli)),
        )
        val dnsServers = c5["dns"]!!.jsonObject["servers"]!!.jsonArray
        val ali = dnsServers.map { it.jsonObject }.first { it["tag"]!!.jsonPrimitive.content == "dns_ali" }
        assertFalse("detour=direct must be omitted from DNS server config", ali.containsKey("detour"))
        assertEquals("udp", ali["type"]!!.jsonPrimitive.content)
        assertEquals("223.5.5.5", ali["server"]!!.jsonPrimitive.content)
        val doh = dnsServers.map { it.jsonObject }.first { it["tag"]!!.jsonPrimitive.content == "dns_doh" }
        assertEquals("proxy", doh["detour"]!!.jsonPrimitive.content)
        assertEquals("dns_ali", c5["dns"]!!.jsonObject["final"]!!.jsonPrimitive.content)
        assertTrue(c5.toString().contains("cn"))

        // 6. No profile -> clear error.
        var threw = false
        try {
            ConfigBuilder.build(NovaData())
        } catch (e: IllegalStateException) {
            threw = true
            assertNotNull(e.message)
            assertFalse(e.message!!.isBlank())
        }
        assertTrue(threw)

        // 6. Invalid outbound JSON is rejected.
        val broken = Profile(id = newId(), name = "Broken", type = "vmess", outboundJson = "not json")
        threw = false
        try {
            ConfigBuilder.build(NovaData(profiles = listOf(broken), settings = AppSettings(activeProfileId = broken.id)))
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun parseSingBoxJsonSubscription() {
        val payload = """
            {
              "outbounds": [
                {"tag":"节点选择","type":"selector","outbounds":["自动选择","东京 01"]},
                {"tag":"自动选择","type":"urltest","outbounds":["东京 01","新加坡 01"]},
                {"tag":"direct","type":"direct"},
                {"tag":"东京 01","type":"vless","server":"jp.example.com","server_port":443,"uuid":"11111111-2222-3333-4444-555555555555","tls":{"enabled":true,"server_name":"jp.example.com"}},
                {"tag":"新加坡 01","type":"anytls","server":"sg.example.com","server_port":8443,"password":"secret","tls":{"enabled":true,"server_name":"sg.example.com"}},
                {"tag":"坏节点","type":"hysteria2","server":"","server_port":0,"password":"x"}
              ]
            }
        """.trimIndent()
        val r1 = SubscriptionImport.parse(payload, "sub-test")
        assertEquals(2, r1.profiles.size)
        assertEquals(listOf("东京 01", "新加坡 01"), r1.profiles.map { it.name })
        assertEquals(listOf("vless", "anytls"), r1.profiles.map { it.type })
        assertEquals(443, r1.profiles[0].port)
        assertTrue(r1.profiles.all { it.id.startsWith("sub-") })
        assertTrue(r1.profiles.all { it.subscriptionId == "sub-test" })
        val outbound = Json.parseToJsonElement(r1.profiles[0].outboundJson).jsonObject
        assertEquals("proxy", outbound["tag"]!!.jsonPrimitive.content)
        assertEquals("jp.example.com", outbound["server"]!!.jsonPrimitive.content)
        // deterministic across refreshes
        val r2 = SubscriptionImport.parse(payload, "sub-test")
        assertEquals(r1.profiles.map { it.id }, r2.profiles.map { it.id })
        // the successful parse produces a valid sing-box config when selected as active node
        val data = NovaData(
            profiles = r1.profiles,
            settings = AppSettings(activeProfileId = r1.profiles[1].id),
        )
        val cfg = ConfigBuilder.build(data)
        assertEquals("anytls", Json.parseToJsonElement(cfg).jsonObject["outbounds"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun detectSubscriptionUrlsAndThemeResolution() {
        assertTrue(SubscriptionImport.looksLikeSubscriptionUrl("https://sub.example.com/s/0123456789abcdef0123456789abcdef?flag=sing-box"))
        assertTrue(SubscriptionImport.looksLikeSubscriptionUrl("  http://example.com/subscribe?token=abc  "))
        assertFalse(SubscriptionImport.looksLikeSubscriptionUrl("ss://YWVzLTEyOC1nY206cGFzcw==@1.2.3.4:8388#name"))
        assertFalse(SubscriptionImport.looksLikeSubscriptionUrl("https://user:pass@example.com:8443"))
        assertFalse(SubscriptionImport.looksLikeSubscriptionUrl("https://a.com/sub\nhttps://b.com/sub"))

        // default cream, light
        val light = resolvePageAppearance(AppearanceSettings(), "home", systemDark = false)
        assertFalse(light.effectiveDark)
        assertEquals("#F8F3EB", com.nova.toolbox.ui.theme.colorToHex(light.palette.background).uppercase())
        // system dark
        val dark = resolvePageAppearance(AppearanceSettings(), "home", systemDark = true)
        assertTrue(dark.effectiveDark)
        assertTrue(dark.palette.dark)
        // per-page dark background flips a light theme page, other pages stay untouched
        val app = AppearanceSettings(
            mode = "light",
            paletteId = "ocean",
            pages = mapOf(
                "home" to PageStyle(background = "#14110F", card = "#1F1A17", accent = "#E0A077"),
                "nodes" to PageStyle(density = "compact", backgroundImage = "aurora"),
            ),
        )
        val home = resolvePageAppearance(app, "home", systemDark = false)
        assertTrue(home.effectiveDark)
        assertEquals("#1F1A17", com.nova.toolbox.ui.theme.colorToHex(home.palette.surface).uppercase())
        assertEquals("#E0A077", com.nova.toolbox.ui.theme.colorToHex(home.palette.primary).uppercase())
        val nodes = resolvePageAppearance(app, "nodes", systemDark = false)
        assertFalse(nodes.effectiveDark)
        assertEquals("compact", nodes.style.density)
        // night gradient forces dark text style
        val night = resolvePageAppearance(AppearanceSettings(mode = "light", pages = mapOf("ai" to PageStyle(backgroundImage = "night"))), "ai", false)
        assertTrue(night.effectiveDark)
    }

    @Test
    fun detectRegionFlagsForNodeNames() {
        assertEquals("jp", RegionFlags.detect("日本东京专线1"))
        assertEquals("kr", RegionFlags.detect("韩国首尔A专线1/稳定/3倍"))
        assertEquals("tw", RegionFlags.detect("台湾台北A专线3/极速/3倍"))
        assertEquals("us", RegionFlags.detect("美国原生住宅10/极速/3倍"))
        assertEquals("hk", RegionFlags.detect("香港A专线/稳定"))
        assertEquals("sg", RegionFlags.detect("Singapore 01"))
        assertEquals("cn", RegionFlags.detect("回国 上海 01"))
        assertEquals("jp", RegionFlags.detect("🇯🇵 日本"))
        assertEquals("jp", RegionFlags.detect("JP01"))
        assertTrue(RegionFlags.detect("No.1 普通节点") == null)
        assertTrue(RegionFlags.detect("📣 账户:demo@example.com") == null)
        assertTrue(RegionFlags.detect("📣 剩余流量:38.85 GB") == null)
        assertTrue(RegionFlags.detect("我的自建节点") == null)
    }

    @Test
    fun udpNodesAreNotTcpProbedAndCatalogIsAvailable() {
        assertTrue(isUdpOnlyProtocol("hysteria2"))
        assertTrue(isUdpOnlyProtocol("TUIC"))
        assertTrue(isUdpOnlyProtocol("wireguard"))
        assertFalse(isUdpOnlyProtocol("vless"))
        assertFalse(isUdpOnlyProtocol("anytls"))
        assertFalse(isUdpOnlyProtocol("shadowsocks"))
        val providers = defaultAiProviders()
        assertTrue(providers.size >= 26)
        assertEquals(providers.size, providers.map { it.id }.toSet().size)
        assertTrue(providers.any { it.id == "deepseek" && it.model == "deepseek-flash" })
        assertTrue(providers.any { it.id == "openai" && it.model == "gpt-6.3-astra" })
        assertTrue(providers.any { it.id == "anthropic" && it.model == "claude-sonnet-5-5" })
        assertTrue(providers.any { it.id == "gemini" && it.model.contains("gemini-4") })
        assertTrue(providers.any { it.id == "xai" && it.model == "grok-4.7" })
        assertTrue(providers.any { it.id == "moonshot" && it.model == "kimi-k3.1-pro" })
        assertTrue(providers.any { it.id == "qwen" && it.model == "qwen4-max" })
        assertTrue(providers.any { it.id == "zhipu" && it.model == "glm-5.4" })
        assertTrue(providers.any { it.id == "minimax" && it.model == "MiniMax-M4" })
        assertTrue(providers.any { it.id == "doubao" && it.model.contains("2-2-turbo") })
        assertTrue(providers.any { it.id == "gemini" && it.kind == "gemini" })
        assertTrue(providers.any { it.id == "anthropic" && it.kind == "anthropic" })
        val deepseek = providers.first { it.id == "deepseek" }
        val models = modelListFor(deepseek, listOf("deepseek-reasoner"))
        assertEquals("deepseek-reasoner", models.first())
        assertTrue("deepseek-chat" in models)
        val custom = AiProvider(id = "custom-x", name = "X", baseUrl = "https://x/v1", model = "my-private-model")
        assertEquals(listOf("my-private-model"), modelListFor(custom))
        assertTrue(supportsOpenAiReasoningEffort("gpt-5-mini"))
        assertTrue(supportsOpenAiReasoningEffort("openai/gpt-oss-120b"))
        assertFalse(supportsOpenAiReasoningEffort("gpt-4o-mini"))
        assertTrue(supportsAnthropicThinking("claude-sonnet-4-5"))
        assertTrue(supportsAnthropicAdaptiveEffort("claude-fable-5-2"))
        assertTrue(supportsAnthropicAdaptiveEffort("claude-haiku-5-5"))
        assertFalse(supportsAnthropicThinking("claude-fable-5-2"))
        assertTrue(geminiUsesThinkingLevel("gemini-4-carbon"))
        assertTrue(geminiUsesThinkingLevel("gemini-3.8-flash"))
        assertFalse(geminiUsesThinkingLevel("gemini-2.5-flash"))
        assertTrue(openAiSupportsNoEffort("gpt-6.3-astra"))
        assertFalse(openAiSupportsNoEffort("o3"))
        assertTrue("gpt-6.3-astra" in MODEL_CATALOG.getValue("openai"))
        assertTrue("claude-fable-5-2" in MODEL_CATALOG.getValue("anthropic"))
        assertTrue("glm-5.4" in MODEL_CATALOG.getValue("zhipu"))
        // Old defaults only map to a newer default; the map must not contain identity mappings.
        assertTrue(LEGACY_DEFAULT_MODELS.values.all { it.first != it.second })
        assertEquals("高", reasoningLevelLabel("high"))
    }
    @Test
    fun chatEditAndRegenerateTruncateHistorySafely() {
        val u1 = ChatMessage(id = "u1", role = "user", content = "first")
        val a1 = ChatMessage(id = "a1", role = "assistant", content = "answer one")
        val toolCall = ChatMessage(
            id = "tc",
            role = "assistant",
            content = "",
            toolCalls = listOf(ToolCall(id = "t1", name = "get_state", arguments = "{}")),
        )
        val toolResult = ChatMessage(
            id = "tr",
            role = "tool",
            content = "ok",
            toolCallId = "t1",
            toolName = "get_state",
        )
        val u2 = ChatMessage(id = "u2", role = "user", content = "second")
        val a2 = ChatMessage(id = "a2", role = "assistant", content = "answer two")
        val history = listOf(u1, a1, toolCall, toolResult, u2, a2)

        // Only the final answer of the newest turn offers regenerate; tool calls are never treated as answers.
        assertEquals("a2", regeneratableAssistantId(history))
        assertEquals("a1", regeneratableAssistantId(history.subList(0, 2)))
        assertNull(regeneratableAssistantId(listOf(u1, toolCall)))
        assertNull(regeneratableAssistantId(listOf(u1)))
        assertNull(regeneratableAssistantId(listOf(a1)))

        // Regenerate keeps the user message(s) and drops the old answer + every tool message of that turn.
        val regenerated = historyForRegenerate(history)
        assertNotNull(regenerated)
        assertEquals(listOf("u1", "a1", "tc", "tr", "u2"), regenerated!!.map { it.id })
        // The newest user message has no answer yet, so the previous turn's answer is not offered as its retry.
        assertNull(regeneratableAssistantId(regenerated))
        assertNull(historyForRegenerate(listOf(a1, toolResult)))

        // Editing an earlier user message keeps the prefix before it and drops all later replies/tool records.
        val editedFirst = editUserMessageForRegeneration(history, "u1", "  first edited  ", now = 42L)
        assertNotNull(editedFirst)
        assertEquals(listOf("u1"), editedFirst!!.map { it.id })
        assertEquals("first edited", editedFirst[0].content)
        assertEquals(42L, editedFirst[0].createdAt)
        assertTrue(editedFirst[0].toolCalls.isEmpty())

        // Editing the latest question drops its old answer and tool round but keeps earlier completed turns.
        val editedSecond = editUserMessageForRegeneration(history, "u2", "second edited", now = 43L)
        assertNotNull(editedSecond)
        assertEquals(listOf("u1", "a1", "tc", "tr", "u2"), editedSecond!!.map { it.id })
        assertEquals("second edited", editedSecond.last().content)
        assertEquals(43L, editedSecond.last().createdAt)
        assertNull(regeneratableAssistantId(editedSecond))

        // Invalid edits are rejected: unknown id, assistant message or blank text.
        assertNull(editUserMessageForRegeneration(history, "missing", "x"))
        assertNull(editUserMessageForRegeneration(history, "a2", "x"))
        assertNull(editUserMessageForRegeneration(history, "u2", "   "))
    }
}
