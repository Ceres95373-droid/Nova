package com.nova.toolbox.engine

import com.nova.toolbox.data.AppSettings
import com.nova.toolbox.data.DnsRule
import com.nova.toolbox.data.DnsServer
import com.nova.toolbox.data.DnsSettings
import com.nova.toolbox.data.NovaData
import com.nova.toolbox.data.RouteRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * 把 [NovaData] 编译成一份完整的 sing-box 1.14 配置 JSON（纯 Kotlin，不依赖 Android）。
 *
 * 生成的结构：
 * - `log`：level（仅允许 info/debug/warn/error，其它回退 info）+ timestamp=true
 * - `dns`：新版 DNS Server 格式（`type` + `tag`），含 servers / rules / final / strategy / disable_cache
 * - `inbounds`：单个 tun 入站 `tun-in`（system 栈、auto_route）
 * - `outbounds`：`proxy`（当前选中的节点，tag 强制覆盖为 proxy）与 `direct`
 * - `route`：auto_detect_interface、default_domain_resolver（= DNS final）、final、rules（可选 sniff + 用户规则）
 *
 * 任何“坏配置”都只会被安静地跳过（无效规则 / 未知 DNS 类型等），不会让整份配置不可用；
 * 只有“没有选中有效节点 / 节点配置损坏”时才抛出带中文说明的 [IllegalStateException]。
 */
object ConfigBuilder {

    private const val TAG_PROXY = "proxy"
    private const val TAG_DIRECT = "direct"
    private const val TAG_TUN = "tun-in"
    private const val TAG_DNS_LOCAL = "dns_local"
    private const val DEFAULT_DNS_SERVER = "8.8.8.8"
    private const val FAKEIP_INET4_RANGE = "198.18.0.0/15"

    private val VALID_LOG_LEVELS = setOf("info", "debug", "warn", "error")
    private val VALID_DNS_STRATEGIES = setOf("prefer_ipv4", "prefer_ipv6", "ipv4_only", "ipv6_only")
    private val REMOTE_DNS_TYPES = setOf("udp", "tcp", "tls", "quic", "https", "h3")
    private val TLS_DNS_TYPES = setOf("tls", "quic", "https", "h3")
    private val DNS_RULE_KINDS = setOf("domain_suffix", "domain_keyword", "domain", "domain_regex")
    private val ALLOWED_PROTOCOLS = setOf("tls", "http", "quic", "dns", "stun", "bittorrent", "dtls", "ssh", "rdp", "ntp")
    private val ALLOWED_NETWORKS = setOf("tcp", "udp", "icmp")

    /**
     * 生成 sing-box 1.14 完整配置 JSON 字符串。
     *
     * @throws IllegalStateException 没有选中节点 / 节点不存在（“还没有选择节点，请先在「节点」页导入并选择一个节点”），
     *                              或节点的 outboundJson 不是合法的 JSON 对象（“节点配置无效：…”）。
     */
    @Throws(IllegalStateException::class)
    fun build(data: NovaData): String {
        val settings = data.settings
        val proxy = buildProxyOutbound(data)
        val dns = buildDns(settings.dns, settings.ipv6)
        val root = buildJsonObject {
            put("log", buildJsonObject {
                put("level", normalizeLogLevel(settings.logLevel))
                put("timestamp", true)
            })
            put("dns", dns.json)
            put("inbounds", buildJsonArray {
                add(buildTunInbound(settings))
            })
            put("outbounds", buildJsonArray {
                add(proxy)
                add(buildJsonObject {
                    put("type", TAG_DIRECT)
                    put("tag", TAG_DIRECT)
                })
            })
            put("route", buildRoute(settings, dns.finalTag))
        }
        return root.toString()
    }

    // ---------------------------------------------------------------- outbounds

    /** 取当前激活节点，深拷贝其 outbound JSON，去掉旧 tag 后统一设为 `proxy`。 */
    private fun buildProxyOutbound(data: NovaData): JsonObject {
        val activeId = data.settings.activeProfileId
        val profile = if (activeId != null) data.profiles.firstOrNull { it.id == activeId } else null
        if (profile == null) {
            throw IllegalStateException("还没有选择节点，请先在「节点」页导入并选择一个节点")
        }
        val label = profile.name.trim().ifEmpty { profile.server.ifBlank { "未命名节点" } }
        val element: JsonElement = try {
            Json.parseToJsonElement(profile.outboundJson)
        } catch (e: Exception) {
            throw IllegalStateException("节点配置无效：节点「$label」的 outboundJson 不是合法的 JSON")
        }
        val obj = element as? JsonObject
            ?: throw IllegalStateException("节点配置无效：节点「$label」的 outboundJson 不是 JSON 对象")
        val type = (obj["type"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim().orEmpty()
        if (type.isEmpty()) {
            throw IllegalStateException("节点配置无效：节点「$label」缺少 type 字段")
        }
        return buildJsonObject {
            put("tag", TAG_PROXY)
            for ((key, value) in obj) {
                if (key != "tag") put(key, value)
            }
        }
    }

    // --------------------------------------------------------------------- tun

    private fun buildTunInbound(settings: AppSettings): JsonObject {
        val mtu = if (settings.mtu >= 1280) settings.mtu.coerceAtMost(65535) else 9000
        return buildJsonObject {
            put("type", "tun")
            put("tag", TAG_TUN)
            put("address", buildJsonArray {
                add(JsonPrimitive("172.19.0.1/30"))
                if (settings.ipv6) add(JsonPrimitive("fdfe:dcba:9876::1/126"))
            })
            put("mtu", mtu)
            put("auto_route", true)
            put("strict_route", settings.strictRoute)
            put("stack", "system")
        }
    }

    // ------------------------------------------------------------------- route

    private fun buildRoute(settings: AppSettings, defaultResolverTag: String): JsonObject {
        val mode = settings.mode.trim().lowercase()
        val finalTag = when (mode) {
            "global" -> TAG_PROXY
            "direct" -> TAG_DIRECT
            // rule 模式以及其它未知值：按 rule 处理，finalOutbound 非法时回退 direct。
            else -> if (settings.finalOutbound.trim().lowercase() == TAG_PROXY) TAG_PROXY else TAG_DIRECT
        }
        val includeUserRules = mode != "global" && mode != "direct"
        val rules = buildJsonArray {
            if (settings.sniff) {
                // 嗅探动作必须排在用户规则之前，且不带任何必填参数。
                add(buildJsonObject { put("action", "sniff") })
            }
            if (includeUserRules) {
                for (rule in settings.rules) {
                    if (!rule.enabled) continue
                    val obj = buildRouteRule(rule) ?: continue
                    add(obj)
                }
            }
        }
        return buildJsonObject {
            put("auto_detect_interface", true)
            put("default_domain_resolver", defaultResolverTag)
            put("final", finalTag)
            put("rules", rules)
        }
    }

    /**
     * 单条用户路由规则 → sing-box route rule。
     * 返回 null 表示规则为空/非法（静默跳过，绝不因为一条坏规则拖垮整份配置）。
     */
    private fun buildRouteRule(rule: RouteRule): JsonObject? {
        val kind = rule.kind.trim().lowercase()
        val values = splitRuleValues(rule.value)
        val base: JsonObject = when (kind) {
            // 忽略规则里填的 value，永远输出 true。
            "ip_is_private" -> buildJsonObject { put("ip_is_private", true) }
            "domain_suffix", "domain_keyword", "domain" -> stringListMatcher(kind, values)
            "domain_regex" -> stringListMatcher(kind, values.filter { isValidRegex(it) })
            "ip_cidr" -> stringListMatcher(kind, values.filter { isValidCidr(it) })
            "port" -> {
                val ports = values.mapNotNull { parsePortNumber(it) }.distinct()
                if (ports.isEmpty()) null else buildJsonObject {
                    put("port", buildJsonArray { ports.forEach { add(JsonPrimitive(it)) } })
                }
            }
            "port_range" -> stringListMatcher(kind, values.mapNotNull { normalizePortRange(it) }.distinct())
            "package_name", "process_name", "rule_set" -> stringListMatcher(kind, values)
            "package_name_regex" -> stringListMatcher(kind, values.filter { isValidRegex(it) })
            "protocol" -> stringListMatcher(
                kind,
                values.map { it.lowercase() }.filter { it in ALLOWED_PROTOCOLS }.distinct(),
            )
            "network" -> stringListMatcher(
                kind,
                values.map { it.lowercase() }.filter { it in ALLOWED_NETWORKS }.distinct(),
            )
            else -> null
        } ?: return null

        return buildJsonObject {
            for ((key, value) in base) put(key, value)
            if (rule.action.trim().lowercase() == "reject") {
                // 拒绝动作不写 outbound；"action":"route" 是默认值，省略。
                put("action", "reject")
            } else {
                put("outbound", if (rule.outbound.trim().lowercase() == TAG_DIRECT) TAG_DIRECT else TAG_PROXY)
            }
        }
    }

    private fun stringListMatcher(key: String, values: List<String>): JsonObject? {
        if (values.isEmpty()) return null
        return buildJsonObject {
            put(key, buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
        }
    }

    // --------------------------------------------------------------------- dns

    private class DnsCandidate(val tag: String, val type: String, val server: String, val source: DnsServer)

    private class BuiltDns(val json: JsonObject, val finalTag: String)

    private fun buildDns(dns: DnsSettings, ipv6: Boolean): BuiltDns {
        // 1) 过滤出可用的 DNS 服务器（唯一 tag；未知类型 / 无 tag 的条目跳过）。
        val candidates = ArrayList<DnsCandidate>()
        val seenTags = HashSet<String>()
        val sourceServers = dns.servers.ifEmpty { listOf(DnsServer(tag = TAG_DNS_LOCAL, type = "local")) }
        for (s in sourceServers) {
            val tag = s.tag.trim()
            if (tag.isEmpty() || tag in seenTags) continue
            seenTags.add(tag)
            val type = normalizeDnsType(s.type)
            when {
                type == "local" -> candidates.add(DnsCandidate(tag, "local", "", s))
                type == "fakeip" -> candidates.add(DnsCandidate(tag, "fakeip", "", s))
                type in REMOTE_DNS_TYPES -> {
                    val server = s.server.trim().ifEmpty { DEFAULT_DNS_SERVER }
                    candidates.add(DnsCandidate(tag, type, server, s))
                }
                else -> seenTags.remove(tag) // 不支持的 DNS 类型：跳过该条目（之后同 tag 的合法条目仍可用）
            }
        }
        if (candidates.isEmpty()) {
            candidates.add(DnsCandidate(TAG_DNS_LOCAL, "local", "", DnsServer(tag = TAG_DNS_LOCAL, type = "local")))
        }
        val tags = candidates.map { it.tag }.toSet()
        val hasLocalTag = TAG_DNS_LOCAL in tags

        // 2) 逐个生成 sing-box 1.14 新版 DNS Server 对象。
        val serverJson = ArrayList<JsonObject>()
        for (c in candidates) {
            val s = c.source
            when (c.type) {
                "local" -> serverJson.add(buildJsonObject {
                    put("type", "local")
                    put("tag", c.tag)
                })
                "fakeip" -> serverJson.add(buildJsonObject {
                    put("type", "fakeip")
                    put("tag", c.tag)
                    put("inet4_range", FAKEIP_INET4_RANGE)
                })
                else -> {
                    val port = s.serverPort.takeIf { it in 1..65535 } ?: defaultDnsPort(c.type)
                    val tlsName = s.tlsServerName.trim().ifEmpty { if (isDomainName(c.server)) c.server else "" }
                    // sing-box rejects a DNS transport whose detour points at the empty built-in
                    // direct outbound ("detour to an empty direct outbound makes no sense").
                    // Direct is already the default behaviour for DNS transports, so "direct"
                    // (stored by older UI/AI versions) is emitted as no detour at all.
                    val detour = s.detour.trim().lowercase().takeIf { it == TAG_PROXY }
                    // 服务器是域名时必须指定解析它的 DNS，否则会解析失败或形成环：
                    // 优先用用户填的合法 tag，其次回退到存在的 dns_local，最后交给 route.default_domain_resolver。
                    val explicitResolver = s.domainResolver.trim()
                    val domainResolver = when {
                        !isDomainName(c.server) -> ""
                        explicitResolver.isNotEmpty() && explicitResolver != c.tag && explicitResolver in tags -> explicitResolver
                        hasLocalTag && c.tag != TAG_DNS_LOCAL -> TAG_DNS_LOCAL
                        else -> ""
                    }
                    serverJson.add(buildJsonObject {
                        put("type", c.type)
                        put("tag", c.tag)
                        put("server", c.server)
                        put("server_port", port)
                        if (c.type == "https" || c.type == "h3") {
                            val path = s.path.trim()
                            if (path.isNotEmpty()) put("path", path)
                        }
                        if (c.type in TLS_DNS_TYPES) {
                            put("tls", buildJsonObject {
                                put("enabled", true)
                                if (tlsName.isNotEmpty()) put("server_name", tlsName)
                                if (s.insecure) put("insecure", true)
                            })
                        }
                        if (detour != null) put("detour", detour)
                        if (domainResolver.isNotEmpty()) put("domain_resolver", domainResolver)
                    })
                }
            }
        }

        // 3) final 必须是实际存在的 server tag。
        val requestedFinal = dns.final.trim()
        val finalTag = if (requestedFinal in tags) requestedFinal else candidates.first().tag

        // 4) strategy：非法值省略；关闭 IPv6 时强制 prefer_ipv4。
        val rawStrategy = dns.strategy.trim().lowercase()
        val strategy = when {
            rawStrategy !in VALID_DNS_STRATEGIES -> ""
            !ipv6 && (rawStrategy == "prefer_ipv6" || rawStrategy == "ipv6_only") -> "prefer_ipv4"
            else -> rawStrategy
        }

        // 5) DNS 规则：仅保留启用、类型合法、server tag 存在的规则。
        val rulesJson = ArrayList<JsonObject>()
        for (rule in dns.rules) {
            if (!rule.enabled) continue
            val kind = rule.kind.trim().lowercase()
            if (kind !in DNS_RULE_KINDS) continue
            val serverTag = rule.server.trim()
            if (serverTag !in tags) continue
            var values = splitRuleValues(rule.value)
            if (kind == "domain_regex") values = values.filter { isValidRegex(it) }
            if (values.isEmpty()) continue
            rulesJson.add(buildJsonObject {
                put(kind, buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
                put("server", serverTag)
            })
        }

        val json = buildJsonObject {
            put("servers", buildJsonArray { serverJson.forEach { add(it) } })
            if (rulesJson.isNotEmpty()) {
                put("rules", buildJsonArray { rulesJson.forEach { add(it) } })
            }
            put("final", finalTag)
            if (strategy.isNotEmpty()) put("strategy", strategy)
            if (dns.disableCache) put("disable_cache", true)
        }
        return BuiltDns(json, finalTag)
    }

    /** 把界面/AI 可能写入的类型别名归一为 sing-box 1.14 的 DNS server type；不支持的类型返回 ""。 */
    private fun normalizeDnsType(raw: String): String = when (val t = raw.trim().lowercase()) {
        "local", "fakeip", "udp", "tcp", "tls", "quic", "https", "h3" -> t
        "http3" -> "h3"
        "http" -> "https"
        "doh" -> "https"
        "dot" -> "tls"
        "doq" -> "quic"
        else -> ""
    }

    private fun defaultDnsPort(type: String): Int = when (type) {
        "udp", "tcp" -> 53
        "tls", "quic" -> 853
        else -> 443 // https / h3
    }

    // ------------------------------------------------------------ normalization

    private fun normalizeLogLevel(raw: String): String {
        val level = raw.trim().lowercase()
        return if (level in VALID_LOG_LEVELS) level else "info"
    }

    /** 规则取值：按英文/中文逗号或换行拆分，去空白、去空项、保序去重。 */
    private fun splitRuleValues(raw: String): List<String> =
        raw.split(',', '，', '\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** 域名类 IP 字面量判断：IPv4 点分十进制或含冒号的 IPv6（不含端口）。 */
    private fun isDomainName(host: String): Boolean {
        val h = host.trim().trimEnd('.')
        if (h.isEmpty()) return false
        if (h.contains(':')) return false
        if (isValidIpv4(h)) return false
        return true
    }

    // -------------------------------------------------------------- validators

    private fun isValidIpv4(text: String): Boolean {
        val parts = text.split('.')
        if (parts.size != 4) return false
        for (p in parts) {
            if (p.isEmpty() || p.length > 3) return false
            if (!p.all { it in '0'..'9' }) return false
            if (p.length > 1 && p[0] == '0') return false // 与 Go netip 一致：拒绝前导 0
            val v = p.toIntOrNull() ?: return false
            if (v !in 0..255) return false
        }
        return true
    }

    private fun isValidIpv6(text: String): Boolean {
        if (text.length < 2 || !text.contains(':')) return false
        if (text.contains('%') || text.contains(' ') || text.contains('/')) return false
        val doubleColon = text.indexOf("::")
        if (doubleColon >= 0) {
            // "::" 只能出现一次，且两侧分组数之和必须小于 8。
            if (text.indexOf("::", doubleColon + 1) >= 0) return false
            val left = countIpv6Groups(text.substring(0, doubleColon)) ?: return false
            val right = countIpv6Groups(text.substring(doubleColon + 2)) ?: return false
            return left + right < 8
        }
        return countIpv6Groups(text) == 8
    }

    /** 数一段（不含 "::"）IPv6 地址占多少个 16 位分组；结尾允许内嵌 IPv4（算 2 组）。非法返回 null。 */
    private fun countIpv6Groups(part: String): Int? {
        if (part.isEmpty()) return 0
        val tokens = part.split(':')
        var count = 0
        for ((index, token) in tokens.withIndex()) {
            if (token.isEmpty()) return null
            if (index == tokens.lastIndex && token.contains('.')) {
                if (!isValidIpv4(token)) return null
                count += 2
            } else {
                if (token.length !in 1..4) return null
                if (!token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                count += 1
            }
        }
        return count
    }

    /** 校验 ip_cidr 条目：支持裸 IP（视为 /32 或 /128）与 CIDR 前缀。 */
    private fun isValidCidr(entry: String): Boolean {
        val slash = entry.indexOf('/')
        if (slash < 0) return isValidIpv4(entry) || isValidIpv6(entry)
        if (entry.indexOf('/', slash + 1) >= 0) return false
        val addr = entry.substring(0, slash)
        val prefixText = entry.substring(slash + 1)
        if (prefixText.isEmpty() || !prefixText.all { it in '0'..'9' }) return false
        val prefix = prefixText.toIntOrNull() ?: return false
        return when {
            isValidIpv4(addr) -> prefix in 0..32
            isValidIpv6(addr) -> prefix in 0..128
            else -> false
        }
    }

    /** 端口：纯数字且 1..65535。 */
    private fun parsePortNumber(raw: String): Int? {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 5 || !t.all { it in '0'..'9' }) return null
        val v = t.toIntOrNull() ?: return null
        return if (v in 1..65535) v else null
    }

    /**
     * 归一化端口范围：支持 "1000:2000"、":3000"、"4000:"、"1000-2000" 与单端口 "443"；
     * 非法返回 null。输出统一为 sing-box 的 "start:end" / ":end" / "start:" 形式。
     */
    private fun normalizePortRange(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val sep = t.indexOfFirst { it == ':' || it == '-' }
        if (sep < 0) {
            val p = parsePortNumber(t) ?: return null
            return "$p:$p"
        }
        val startText = t.substring(0, sep).trim()
        val endText = t.substring(sep + 1).trim()
        if (startText.contains(':') || startText.contains('-') || endText.contains(':') || endText.contains('-')) return null
        if (startText.isEmpty() && endText.isEmpty()) return null
        val start = if (startText.isEmpty()) 1 else parsePortNumber(startText) ?: return null
        val end = if (endText.isEmpty()) 65535 else parsePortNumber(endText) ?: return null
        if (start > end) return null
        return when {
            startText.isEmpty() -> ":$end"
            endText.isEmpty() -> "$start:"
            else -> "$start:$end"
        }
    }

    /**
     * 正则合法性检查：Kotlin 正则能编译，且不包含 Go RE2（sing-box 使用的引擎）明确不支持的
     * 环视与反向引用，避免把一条坏正则带进配置导致 sing-box 启动失败。
     */
    private fun isValidRegex(pattern: String): Boolean {
        if (pattern.isEmpty()) return false
        if (pattern.contains("(?=") || pattern.contains("(?!") || pattern.contains("(?<=") || pattern.contains("(?<!")) return false
        if (Regex("""\\[1-9]""").containsMatchIn(pattern)) return false
        return try {
            Regex(pattern)
            true
        } catch (e: Exception) {
            false
        }
    }
}
