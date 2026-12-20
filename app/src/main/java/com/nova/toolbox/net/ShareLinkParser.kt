package com.nova.toolbox.net

import com.nova.toolbox.data.Profile
import com.nova.toolbox.data.newId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * 节点分享链接 / 订阅内容解析器（纯 Kotlin，不依赖 Android API）。
 *
 * 约定：
 * - 每个 [Profile.outboundJson] 都是可直接放进 sing-box 1.14 `outbounds` 的 JSON 对象
 *   （自带 `"tag":"proxy"`，ConfigBuilder 会覆盖 tag）；
 * - 任何单条坏链接只会进入 [ParseResult.errors]，[parse] 本身不会抛出异常；
 * - 支持的 scheme：`ss`、`vmess`、`vless`、`trojan`、`hysteria2`/`hy2`、`tuic`、
 *   `socks`/`socks5`/`socks5h`、`http`/`https`（仅当带 `@` 且有显式端口时视为 HTTP 代理节点）；
 *   `ssr`、`wireguard` 等不支持的 scheme 会记入 errors。
 */
object ShareLinkParser {

    /** 解析结果：成功解析出的节点，以及逐条错误说明（英文短句，已带 scheme 前缀）。 */
    data class ParseResult(val profiles: List<Profile>, val errors: List<String>)

    // ------------------------------------------------------------------ public

    /**
     * 解析一段分享链接文本。
     *
     * - 普通文本：按行解析，空行与 `#` 开头的注释行会被忽略；
     * - 整段 Base64（标准 / URL-safe、带或不带 `=` 填充、带换行）编码的订阅内容会自动解码；
     * - `http(s)://` 且不带 `@`（或不带显式端口）的行视为订阅地址，跳过并记入 errors。
     *
     * @param text 原始文本（粘贴内容、订阅响应体、二维码文本等）
     * @param subscriptionId 非 null 时节点 id 由 `"sub-" + sha1("$subscriptionId|$link").take(16)` 决定，
     *                       订阅刷新后未发生变化的节点 id 保持不变；为 null 时 id 随机生成。
     */
    fun parse(text: String, subscriptionId: String? = null): ParseResult {
        val profiles = ArrayList<Profile>()
        val errors = ArrayList<String>()
        try {
            if (text.isBlank()) return ParseResult(emptyList(), emptyList())
            val payload = decodePayloadIfNeeded(text)
            val normalized = payload.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n')
            val seenLines = HashSet<String>()
            for (rawLine in normalized.split('\n')) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                // 同一段文本里完全相同的链接只保留一条（订阅模式下它们的确定性 id 也相同）。
                if (!seenLines.add(line)) continue
                val schemeEnd = line.indexOf("://")
                if (schemeEnd <= 0) {
                    errors.add("invalid link: ${abbreviate(line)}")
                    continue
                }
                val scheme = line.substring(0, schemeEnd).lowercase()
                try {
                    profiles.add(parseLine(line, scheme, subscriptionId))
                } catch (e: LinkParseException) {
                    errors.add(if (e.verbatim) e.message.orEmpty() else "${schemeLabel(scheme)}: ${e.message.orEmpty()}")
                } catch (e: Exception) {
                    errors.add("${schemeLabel(scheme)}: ${e.message?.takeIf { it.isNotBlank() } ?: "parse failed"}")
                }
            }
        } catch (e: Exception) {
            // 兜底：parse() 对外永远不抛异常。
            errors.add("parse failed: ${e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName}")
        }
        return ParseResult(profiles, errors)
    }

    // --------------------------------------------------------------- dispatch

    private fun parseLine(line: String, scheme: String, subscriptionId: String?): Profile = when (scheme) {
        "ss" -> parseShadowsocks(line, subscriptionId)
        "vmess" -> parseVmess(line, subscriptionId)
        "vless" -> parseVless(line, subscriptionId)
        "trojan" -> parseTrojan(line, subscriptionId)
        "hysteria2", "hy2" -> parseHysteria2(line, subscriptionId)
        "tuic" -> parseTuic(line, subscriptionId)
        "socks", "socks5", "socks5h" -> parseSocks(line, subscriptionId)
        "http", "https" -> parseHttpProxy(line, scheme, subscriptionId)
        else -> throw LinkParseException("unsupported scheme: $scheme", verbatim = true)
    }

    private fun schemeLabel(scheme: String): String = when (scheme) {
        "hy2" -> "hysteria2"
        "socks5", "socks5h" -> "socks"
        else -> scheme
    }

    // ------------------------------------------------------------ shadowsocks

    private fun parseShadowsocks(line: String, subscriptionId: String?): Profile {
        val afterScheme = line.substring("ss://".length)
        val hashIdx = afterScheme.indexOf('#')
        val fragmentRaw = if (hashIdx >= 0) afterScheme.substring(hashIdx + 1) else ""
        val beforeHash = if (hashIdx >= 0) afterScheme.substring(0, hashIdx) else afterScheme
        val qIdx = beforeHash.indexOf('?')
        val queryRaw = if (qIdx >= 0) beforeHash.substring(qIdx + 1) else ""
        val body = (if (qIdx >= 0) beforeHash.substring(0, qIdx) else beforeHash).trim()
        if (body.isEmpty()) throw LinkParseException("empty link")
        val params = parseQuery(queryRaw)

        val method: String
        val password: String
        val server: String
        val port: Int
        val atIdx = body.lastIndexOf('@')
        if (atIdx > 0) {
            // SIP002: ss://userinfo@host:port[/][?plugin=...][#name]
            val userInfoRaw = body.substring(0, atIdx).trim()
            var hostPortRaw = body.substring(atIdx + 1).trim()
            val slash = hostPortRaw.indexOf('/')
            if (slash >= 0) hostPortRaw = hostPortRaw.substring(0, slash)
            val hp = parseHostPort(hostPortRaw)
            server = hp.host.trim()
            if (server.isEmpty()) throw LinkParseException("missing server address")
            if (!hp.hasPort) throw LinkParseException("missing port")
            port = hp.validPort ?: throw LinkParseException("invalid port: ${portTextForError(hp.portText)}")
            val creds = decodeShadowsocksCredentials(userInfoRaw)
            method = creds.first
            password = creds.second
        } else {
            // Legacy: ss://base64(method:password@host:port)[#name]
            // 标准 base64 自身可能包含 '/'，所以不能按 URL 路径规则切分，必须整体解码。
            val decoded = decodeLegacyShadowsocks(body) ?: throw LinkParseException("invalid base64")
            val at = decoded.lastIndexOf('@')
            if (at <= 0) throw LinkParseException("invalid link")
            val credPart = decoded.substring(0, at)
            val hostPart = decoded.substring(at + 1)
            val colon = credPart.indexOf(':')
            if (colon <= 0) throw LinkParseException("invalid method or password")
            method = credPart.substring(0, colon).trim()
            password = credPart.substring(colon + 1)
            if (method.isEmpty()) throw LinkParseException("missing method")
            val hp = parseHostPort(hostPart)
            server = hp.host.trim()
            if (server.isEmpty()) throw LinkParseException("missing server address")
            if (!hp.hasPort) throw LinkParseException("missing port")
            port = hp.validPort ?: throw LinkParseException("invalid port: ${portTextForError(hp.portText)}")
        }

        // SIP003 插件：plugin=obfs-local;obfs=http;obfs-host=example.com
        val pluginRaw = params["plugin"]?.trim().orEmpty()
        val plugin = pluginRaw.substringBefore(';').trim()
        val pluginOpts = if (pluginRaw.contains(';')) pluginRaw.substringAfter(';').trim() else ""

        val outbound = buildJsonObject {
            put("type", "shadowsocks")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("method", method)
            put("password", password)
            if (plugin.isNotEmpty()) put("plugin", plugin)
            if (plugin.isNotEmpty() && pluginOpts.isNotEmpty()) put("plugin_opts", pluginOpts)
        }
        val name = cleanName(urlDecode(fragmentRaw, plusAsSpace = true)).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "shadowsocks", server, port, outbound)
    }

    /** SIP002 userinfo：可能是明文 `method:password`（可 URL 编码），也可能是 base64(method:password)。 */
    private fun decodeShadowsocksCredentials(userInfoRaw: String): Pair<String, String> {
        val decoded = urlDecode(userInfoRaw, plusAsSpace = false).trim()
        if (decoded.contains(':')) {
            val method = decoded.substringBefore(':').trim()
            val password = decoded.substringAfter(':')
            if (method.isNotEmpty()) return method to password
        }
        val candidates = listOf(decoded, userInfoRaw.trim()).distinct()
        for (candidate in candidates) {
            val bytes = decodeBase64(candidate) ?: continue
            val text = String(bytes, Charsets.UTF_8)
            if (text.contains(':')) {
                val method = text.substringBefore(':').trim()
                val password = text.substringAfter(':')
                if (method.isNotEmpty()) return method to password
            }
        }
        throw LinkParseException("invalid userinfo")
    }

    /**
     * 旧版 ss 链接：整段 base64 解码为 `method:password@host:port`。
     * 返回第一个能解码出的文本（优先含 '@' 与 ':' 的候选）；全部解码失败返回 null。
     */
    private fun decodeLegacyShadowsocks(body: String): String? {
        val decodedUrl = urlDecode(body, plusAsSpace = false).trim()
        val candidates = listOf(body, body.trimEnd('/'), decodedUrl, decodedUrl.trimEnd('/')).distinct()
        var best: String? = null
        for (candidate in candidates) {
            if (candidate.isEmpty()) continue
            val bytes = decodeBase64(candidate) ?: continue
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.contains('@') && text.contains(':')) return text
            if (best == null) best = text
        }
        return best
    }

    // ------------------------------------------------------------------ vmess

    /** v2rayN 风格的 vmess://base64(JSON)。 */
    private fun parseVmess(line: String, subscriptionId: String?): Profile {
        val afterScheme = line.substring("vmess://".length)
        val hashIdx = afterScheme.indexOf('#')
        val fragmentRaw = if (hashIdx >= 0) afterScheme.substring(hashIdx + 1) else ""
        val bodyRaw = (if (hashIdx >= 0) afterScheme.substring(0, hashIdx) else afterScheme).trim()
        // Xray 风格的 URL 形式 vmess://uuid@host:port?...#name：base64 字母表不含 '@'，可直接区分。
        if (bodyRaw.substringBefore('?').contains('@')) {
            return parseVmessUrlStyle(line, subscriptionId)
        }
        val payload = bodyRaw.substringBefore('?').trim()
        val jsonText = decodeVmessPayload(payload) ?: throw LinkParseException("invalid base64")
        val obj = try {
            Json.parseToJsonElement(jsonText) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: throw LinkParseException("invalid JSON")

        val server = stripBrackets(obj.string("add").trim())
        if (server.isEmpty()) throw LinkParseException("missing server address")
        val portText = obj.string("port").trim()
        val port = parsePortStrict(portText) ?: throw LinkParseException("invalid port${if (portText.isNotEmpty()) ": $portText" else ""}")
        val uuid = obj.string("id").trim()
        if (uuid.isEmpty()) throw LinkParseException("missing uuid")
        val aid = obj.string("aid").trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
        val security = listOf(obj.string("scy"), obj.string("security"))
            .map { it.trim().lowercase() }
            .firstOrNull { it in VMESS_SECURITY_VALUES } ?: "auto"

        val net = obj.string("net").trim()
        val host = obj.string("host").trim()
        val path = obj.string("path").trim()
        val serviceName = obj.string("serviceName").trim().ifEmpty { obj.string("servicename").trim() }
        val transport = buildTransport(net, host, path, serviceName)

        val tlsMode = obj.string("tls").trim().lowercase()
        val tls = if (tlsMode == "tls" || tlsMode == "true") {
            val sni = obj.string("sni").trim()
            val fp = obj.string("fp").trim().ifEmpty { obj.string("fingerprint").trim() }
            buildTls(
                serverName = nameForTls(sni, host, server),
                insecure = false,
                alpn = obj.stringList("alpn"),
                utlsFingerprint = fp.ifEmpty { "chrome" },
            )
        } else {
            null
        }

        val name = cleanName(obj.string("ps")).ifEmpty { cleanName(urlDecode(fragmentRaw, plusAsSpace = true)) }.ifEmpty { "$server:$port" }
        val outbound = buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("security", security)
            put("alter_id", aid)
            if (tls != null) put("tls", tls)
            if (transport != null) put("transport", transport)
        }
        return makeProfile(subscriptionId, line, name, "vmess", server, port, outbound)
    }

    /** vmess 的 base64 载荷：先尝试标准/URL-safe 解码并去空白，解码成功但非 JSON 时交给上层报 invalid JSON。 */
    private fun decodeVmessPayload(payload: String): String? {
        if (payload.isEmpty()) return null
        val cleaned = payload.filterNot { it.isWhitespace() }
        val urlDecoded = urlDecode(cleaned, plusAsSpace = false).filterNot { it.isWhitespace() }
        val candidates = listOf(cleaned, urlDecoded).distinct()
        var fallback: String? = null
        for (candidate in candidates) {
            val bytes = decodeBase64(candidate) ?: continue
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.startsWith("{") || text.startsWith("[")) return text
            if (fallback == null) fallback = text
        }
        return fallback
    }

    /** Xray 新版 URL 形式的 vmess 链接（`vmess://uuid@host:port?...`），作为 base64 JSON 的补充兼容。 */
    private fun parseVmessUrlStyle(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val uuid = urlDecode(l.userInfo, plusAsSpace = false).trim()
        if (uuid.isEmpty()) throw LinkParseException("missing uuid")
        val server = requireHost(l)
        val port = requirePort(l)
        val p = l.params
        val enc = p["encryption"]?.trim()?.lowercase().orEmpty()
        val security = if (enc in VMESS_SECURITY_VALUES) enc else "auto"
        val aid = (p["alterid"] ?: p["aid"])?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val host = p["host"]?.trim().orEmpty()
        val path = p["path"]?.trim().orEmpty()
        val serviceName = p["servicename"]?.trim().orEmpty()
        val transport = buildTransport(p["type"]?.trim().orEmpty(), host, path, serviceName)
        val tlsMode = p["security"]?.trim()?.lowercase().orEmpty()
        val tls = if (tlsMode == "tls") {
            buildTls(
                serverName = nameForTls(p["sni"]?.trim().orEmpty(), host, server),
                insecure = false,
                alpn = splitList(p["alpn"].orEmpty()),
                utlsFingerprint = p["fp"]?.trim().orEmpty().ifEmpty { "chrome" },
            )
        } else {
            null
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        val outbound = buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("security", security)
            put("alter_id", aid)
            if (tls != null) put("tls", tls)
            if (transport != null) put("transport", transport)
        }
        return makeProfile(subscriptionId, line, name, "vmess", server, port, outbound)
    }

    // ------------------------------------------------------------------- vless

    private fun parseVless(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val uuid = urlDecode(l.userInfo, plusAsSpace = false).trim()
        if (uuid.isEmpty()) throw LinkParseException("missing uuid")
        val server = requireHost(l)
        val port = requirePort(l)
        val p = l.params
        // sing-box 只支持 xtls-rprx-vision；Xray 的 -udp443 变体折叠为 vision。
        val rawFlow = p["flow"]?.trim().orEmpty()
        val flow = when (rawFlow.lowercase()) {
            "xtls-rprx-vision", "xtls-rprx-vision-udp443" -> "xtls-rprx-vision"
            else -> ""
        }
        val security = p["security"]?.trim()?.lowercase().orEmpty()
        val sni = p["sni"]?.trim().orEmpty()
        val fp = p["fp"]?.trim().orEmpty()
        val pbk = p["pbk"]?.trim().orEmpty()
        val sid = p["sid"]?.trim().orEmpty()
        val alpn = splitList(p["alpn"].orEmpty())
        val host = p["host"]?.trim().orEmpty()
        val path = p["path"]?.trim().orEmpty()
        val serviceName = p["servicename"]?.trim().orEmpty()
        val insecure = isTruthy(p["allowinsecure"]) || isTruthy(p["insecure"])
        // encryption 参数：sing-box 的 VLESS 出站没有加密选项，非 none 时忽略。
        val transport = buildTransport(p["type"]?.trim().orEmpty(), host, path, serviceName)
        val tls: JsonObject? = when (security) {
            "tls" -> buildTls(
                serverName = nameForTls(sni, host, server),
                insecure = insecure,
                alpn = alpn,
                utlsFingerprint = fp.ifEmpty { "chrome" },
            )
            "reality" -> {
                if (pbk.isEmpty()) throw LinkParseException("reality missing pbk")
                buildTls(
                    serverName = nameForTls(sni, host, server),
                    insecure = insecure,
                    alpn = alpn,
                    utlsFingerprint = fp.ifEmpty { "chrome" },
                    reality = pbk to sid,
                )
            }
            else -> null
        }
        val outbound = buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            if (flow.isNotEmpty()) put("flow", flow)
            if (tls != null) put("tls", tls)
            if (transport != null) put("transport", transport)
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "vless", server, port, outbound)
    }

    // ------------------------------------------------------------------ trojan

    private fun parseTrojan(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val password = urlDecode(l.userInfo, plusAsSpace = false)
        if (password.isEmpty()) throw LinkParseException("missing password")
        val server = requireHost(l)
        val port = requirePort(l)
        val p = l.params
        val sni = p["sni"]?.trim().orEmpty().ifEmpty { p["peer"]?.trim().orEmpty() }
        val insecure = isTruthy(p["allowinsecure"]) || isTruthy(p["insecure"])
        val alpn = splitList(p["alpn"].orEmpty())
        val fp = p["fp"]?.trim().orEmpty()
        val host = p["host"]?.trim().orEmpty()
        val path = p["path"]?.trim().orEmpty()
        val serviceName = p["servicename"]?.trim().orEmpty()
        val transport = buildTransport(p["type"]?.trim().orEmpty(), host, path, serviceName)
        // Trojan 始终启用 TLS；仅当链接给出 fp 时才添加 uTLS 指纹。
        val tls = buildTls(
            serverName = nameForTls(sni, host, server),
            insecure = insecure,
            alpn = alpn,
            utlsFingerprint = fp.takeIf { it.isNotEmpty() },
        )
        val outbound = buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("password", password)
            put("tls", tls)
            if (transport != null) put("transport", transport)
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "trojan", server, port, outbound)
    }

    // --------------------------------------------------------------- hysteria2

    private fun parseHysteria2(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val p = l.params
        // sing-box 的 TLS 配置无法表达 Hysteria2 的证书公钥固定（pinSHA256 是证书哈希，不是公钥哈希）。
        if (p.containsKey("pinsha256")) throw LinkParseException("unsupported parameter: pinSHA256")
        val server = requireHost(l)
        val port = requirePort(l, default = 443)
        // 密码可以包含 ':'；userinfo 已按最后一个 '@' 切分，这里只做百分号解码（'+' 保持原样）。
        val userInfoPassword = urlDecode(l.userInfo, plusAsSpace = false)
        val password = userInfoPassword.ifEmpty { p["auth"] ?: "" }
        val sni = p["sni"]?.trim().orEmpty().ifEmpty { p["peer"]?.trim().orEmpty() }
        val insecure = isTruthy(p["insecure"]) || isTruthy(p["allowinsecure"])
        val alpn = splitList(p["alpn"].orEmpty())
        val obfsType = p["obfs"]?.trim()?.lowercase().orEmpty()
        val obfsPassword = p["obfs-password"]?.trim().orEmpty().ifEmpty { p["obfspassword"]?.trim().orEmpty() }
        if (obfsType.isNotEmpty()) {
            if (obfsType !in HYSTERIA2_OBFS_TYPES) throw LinkParseException("unsupported obfs type: $obfsType")
            if (obfsPassword.isEmpty()) throw LinkParseException("missing obfs-password")
        }
        val up = parsePositiveInt(p["upmbps"] ?: p["up"])
        val down = parsePositiveInt(p["downmbps"] ?: p["down"])
        val serverPorts = parseHysteria2Ports(p["mport"])
        val outbound = buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            if (serverPorts.isNotEmpty()) {
                put("server_ports", buildJsonArray { serverPorts.forEach { add(JsonPrimitive(it)) } })
            }
            if (up != null) put("up_mbps", up)
            if (down != null) put("down_mbps", down)
            if (obfsType.isNotEmpty()) {
                put("obfs", buildJsonObject {
                    put("type", obfsType)
                    put("password", obfsPassword)
                })
            }
            put("password", password)
            put("tls", buildTls(serverName = sni.ifBlank { server }, insecure = insecure, alpn = alpn))
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "hysteria2", server, port, outbound)
    }

    /** `mport=20000-30000,40000` → sing-box `server_ports` 列表 `["20000:30000", "40000:40000"]`。 */
    private fun parseHysteria2Ports(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        for (part in text.split(',')) {
            val token = part.trim()
            if (token.isEmpty()) continue
            val sep = token.indexOfFirst { it == '-' || it == ':' }
            if (sep < 0) {
                val single = parsePortStrict(token) ?: continue
                result.add("$single:$single")
            } else {
                val startText = token.substring(0, sep).trim()
                val endText = token.substring(sep + 1).trim()
                val start = parsePortStrict(startText) ?: continue
                val end = parsePortStrict(endText) ?: continue
                if (start <= end) result.add("$start:$end")
            }
        }
        return result
    }

    // -------------------------------------------------------------------- tuic

    private fun parseTuic(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val rawUserInfo = l.userInfo
        if (rawUserInfo.isEmpty()) throw LinkParseException("missing uuid")
        val decodedAll = urlDecode(rawUserInfo, plusAsSpace = false)
        val uuid: String
        val password: String
        if (rawUserInfo.contains(':')) {
            // 先按原始 ':' 切分再分别解码，密码里允许出现冒号（%3A 或原文）。
            uuid = urlDecode(rawUserInfo.substringBefore(':'), plusAsSpace = false).trim()
            password = urlDecode(rawUserInfo.substringAfter(':'), plusAsSpace = false)
        } else if (decodedAll.contains(':')) {
            uuid = decodedAll.substringBefore(':').trim()
            password = decodedAll.substringAfter(':')
        } else {
            uuid = decodedAll.trim()
            password = ""
        }
        if (uuid.isEmpty()) throw LinkParseException("missing uuid")
        val server = requireHost(l)
        val port = requirePort(l)
        val p = l.params
        val congestion = p["congestion_control"]?.trim()?.lowercase().orEmpty()
            .takeIf { it in TUIC_CONGESTION_CONTROLS }.orEmpty()
        val relayMode = p["udp_relay_mode"]?.trim()?.lowercase().orEmpty()
            .takeIf { it in TUIC_UDP_RELAY_MODES }.orEmpty()
        val alpn = splitList(p["alpn"].orEmpty())
        val sni = p["sni"]?.trim().orEmpty()
        val insecure = isTruthy(p["allowinsecure"]) || isTruthy(p["insecure"])
        val disableSni = isTruthy(p["disable_sni"])
        val outbound = buildJsonObject {
            put("type", "tuic")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("password", password)
            if (congestion.isNotEmpty()) put("congestion_control", congestion)
            if (relayMode.isNotEmpty()) put("udp_relay_mode", relayMode)
            put("tls", buildTls(serverName = sni.ifBlank { server }, insecure = insecure, alpn = alpn, disableSni = disableSni))
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "tuic", server, port, outbound)
    }

    // ------------------------------------------------------------------- socks

    private fun parseSocks(line: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        val server = requireHost(l)
        val port = requirePort(l)
        var username = ""
        var password = ""
        val rawUserInfo = l.userInfo
        if (rawUserInfo.isNotEmpty()) {
            val decoded = urlDecode(rawUserInfo, plusAsSpace = false)
            if (decoded.contains(':')) {
                username = decoded.substringBefore(':')
                password = decoded.substringAfter(':')
            } else {
                // socks:// 常见为 base64(user:pass)，也兼容纯用户名。
                val bytes = decodeBase64(rawUserInfo.trim()) ?: decodeBase64(decoded.trim())
                val text = bytes?.let { String(it, Charsets.UTF_8).trim() }?.takeIf { it.contains(':') }
                if (text != null) {
                    username = text.substringBefore(':')
                    password = text.substringAfter(':')
                } else {
                    username = decoded
                }
            }
        }
        val outbound = buildJsonObject {
            put("type", "socks")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("version", "5")
            if (username.isNotEmpty()) put("username", username)
            if (password.isNotEmpty()) put("password", password)
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "socks", server, port, outbound)
    }

    // -------------------------------------------------------------- http proxy

    private fun parseHttpProxy(line: String, scheme: String, subscriptionId: String?): Profile {
        val l = splitLink(line)
        // 只有带 '@' 且带显式端口的 http(s) URL 才当作代理节点，否则一律视为订阅地址。
        if (l.userInfo.isEmpty()) {
            throw LinkParseException("subscription URL, skipped (not a proxy node): ${abbreviate(line, 160)}", verbatim = true)
        }
        if (!l.hasPort) {
            throw LinkParseException("http(s) link without explicit port, skipped: ${abbreviate(line, 160)}", verbatim = true)
        }
        val port = l.validPort ?: throw LinkParseException("invalid port: ${portTextForError(l.portText)}")
        val server = requireHost(l)
        val decoded = urlDecode(l.userInfo, plusAsSpace = false)
        var username = ""
        var password = ""
        if (decoded.contains(':')) {
            username = decoded.substringBefore(':')
            password = decoded.substringAfter(':')
        } else {
            username = decoded
        }
        val outbound = buildJsonObject {
            put("type", "http")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            if (username.isNotEmpty()) put("username", username)
            if (password.isNotEmpty()) put("password", password)
            if (scheme == "https") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", server)
                })
            }
        }
        val name = cleanName(l.fragment).ifEmpty { "$server:$port" }
        return makeProfile(subscriptionId, line, name, "http", server, port, outbound)
    }

    // ---------------------------------------------------------------- outbound

    /**
     * 按 v2ray 传输层参数生成 sing-box `transport` 对象。
     * tcp / raw / none → null（无 transport 字段）；ws、grpc、http(h2) 支持；
     * 其它（kcp、quic、httpupgrade、xhttp 等）sing-box 不支持，直接报错。
     */
    private fun buildTransport(netRaw: String, host: String, path: String, serviceName: String): JsonObject? {
        val net = netRaw.trim().lowercase()
        return when (net) {
            "", "tcp", "raw", "none" -> null
            "ws", "websocket" -> buildJsonObject {
                put("type", "ws")
                put("path", path.ifBlank { "/" })
                if (host.isNotBlank()) {
                    put("headers", buildJsonObject { put("Host", host) })
                }
            }
            "grpc" -> buildJsonObject {
                put("type", "grpc")
                put("service_name", serviceName.ifBlank { path })
            }
            "http", "h2" -> buildJsonObject {
                put("type", "http")
                put("path", path.ifBlank { "/" })
                val hosts = host.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (hosts.isNotEmpty()) {
                    put("host", buildJsonArray { hosts.forEach { add(JsonPrimitive(it)) } })
                }
            }
            else -> throw LinkParseException("unsupported network: ${netRaw.trim()}")
        }
    }

    /**
     * 生成 TLS 对象。
     * @param utlsFingerprint null 表示不写 utls；非 null 时写入 `utls{enabled:true, fingerprint}`（空串回退 chrome）
     * @param reality 非 null 时写入 `reality{enabled:true, public_key, short_id}`
     */
    private fun buildTls(
        serverName: String,
        insecure: Boolean = false,
        alpn: List<String> = emptyList(),
        utlsFingerprint: String? = null,
        disableSni: Boolean = false,
        reality: Pair<String, String>? = null,
    ): JsonObject = buildJsonObject {
        put("enabled", true)
        if (disableSni) put("disable_sni", true)
        if (serverName.isNotEmpty()) put("server_name", serverName)
        if (insecure) put("insecure", true)
        if (alpn.isNotEmpty()) put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
        if (utlsFingerprint != null) {
            put("utls", buildJsonObject {
                put("enabled", true)
                put("fingerprint", utlsFingerprint.ifBlank { "chrome" })
            })
        }
        if (reality != null) {
            put("reality", buildJsonObject {
                put("enabled", true)
                put("public_key", reality.first)
                put("short_id", reality.second)
            })
        }
    }

    /** TLS 的 server_name 回退顺序：sni → host（取第一个）→ server。 */
    private fun nameForTls(sni: String, host: String, server: String): String =
        sni.ifBlank { firstHost(host) }.ifBlank { server }

    // ------------------------------------------------------------- url parsing

    private class LinkParseException(message: String, val verbatim: Boolean = false) : Exception(message)

    private class HostPortInfo(val host: String, val hasPort: Boolean, val portText: String) {
        /** 仅当端口是 1..65535 的纯数字时返回，否则 null。 */
        val validPort: Int? get() = if (hasPort) parsePortStrict(portText) else null
    }

    private class RawLink(
        val userInfo: String,
        val host: String,
        val hasPort: Boolean,
        val portText: String,
        val params: Map<String, String>,
        val fragment: String,
    ) {
        val validPort: Int? get() = if (hasPort) parsePortStrict(portText) else null
    }

    /** 手工拆分 `scheme://[userinfo@]host[:port][/path][?query][#fragment]`，兼容 IPv6 中括号与未编码字符。 */
    private fun splitLink(line: String): RawLink {
        val schemeEnd = line.indexOf("://")
        if (schemeEnd <= 0) throw LinkParseException("invalid link")
        val afterScheme = line.substring(schemeEnd + 3)
        val hashIdx = afterScheme.indexOf('#')
        val fragmentRaw = if (hashIdx >= 0) afterScheme.substring(hashIdx + 1) else ""
        val beforeHash = if (hashIdx >= 0) afterScheme.substring(0, hashIdx) else afterScheme
        val qIdx = beforeHash.indexOf('?')
        val queryRaw = if (qIdx >= 0) beforeHash.substring(qIdx + 1) else ""
        val beforeQuery = if (qIdx >= 0) beforeHash.substring(0, qIdx) else beforeHash
        val slashIdx = beforeQuery.indexOf('/')
        val authority = if (slashIdx >= 0) beforeQuery.substring(0, slashIdx) else beforeQuery
        val atIdx = authority.lastIndexOf('@')
        val userInfo = if (atIdx >= 0) authority.substring(0, atIdx) else ""
        val hostPortRaw = if (atIdx >= 0) authority.substring(atIdx + 1) else authority
        val hp = parseHostPort(hostPortRaw)
        return RawLink(
            userInfo = userInfo,
            host = hp.host,
            hasPort = hp.hasPort,
            portText = hp.portText,
            params = parseQuery(queryRaw),
            fragment = urlDecode(fragmentRaw, plusAsSpace = true),
        )
    }

    /** 解析 host[:port]，支持 `[IPv6]:port`、裸 IPv6（无端口）与普通主机名。 */
    private fun parseHostPort(raw: String): HostPortInfo {
        val t = raw.trim()
        if (t.isEmpty()) return HostPortInfo("", false, "")
        if (t.startsWith("[")) {
            val end = t.indexOf(']')
            if (end < 0) return HostPortInfo("", false, "")
            val host = t.substring(1, end).trim()
            val rest = t.substring(end + 1).trim()
            return when {
                rest.isEmpty() -> HostPortInfo(host, false, "")
                rest.startsWith(":") -> HostPortInfo(host, true, rest.substring(1).trim())
                else -> HostPortInfo("", false, "")
            }
        }
        val first = t.indexOf(':')
        if (first < 0) return HostPortInfo(t, false, "")
        if (first != t.lastIndexOf(':')) {
            // 多个冒号且没有中括号：当作裸 IPv6 地址（无端口）。
            return HostPortInfo(t, false, "")
        }
        return HostPortInfo(t.substring(0, first).trim(), true, t.substring(first + 1).trim())
    }

    /** 解析查询串：key 统一小写，key/value 都做 URL 解码（'+' 视为空格）。 */
    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in raw.split('&')) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val keyRaw = if (eq >= 0) part.substring(0, eq) else part
            val valueRaw = if (eq >= 0) part.substring(eq + 1) else ""
            val key = urlDecode(keyRaw, plusAsSpace = true).trim().lowercase()
            if (key.isEmpty()) continue
            val value = urlDecode(valueRaw, plusAsSpace = true)
            // 同一参数出现多次时保留第一个非空值。
            if (!result.containsKey(key) || result[key].isNullOrEmpty()) result[key] = value
        }
        return result
    }

    private fun requireHost(l: RawLink): String {
        val host = stripBrackets(l.host.trim())
        if (host.isEmpty()) throw LinkParseException("missing server address")
        return host
    }

    private fun requirePort(l: RawLink, default: Int? = null): Int {
        if (l.hasPort) {
            return l.validPort ?: throw LinkParseException("invalid port: ${portTextForError(l.portText)}")
        }
        return default ?: throw LinkParseException("missing port")
    }

    private fun portTextForError(text: String): String = text.ifEmpty { "(empty)" }

    /** 严格端口解析：纯数字且 1..65535。 */
    private fun parsePortStrict(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty() || t.length > 5 || !t.all { it in '0'..'9' }) return null
        val v = t.toIntOrNull() ?: return null
        return if (v in 1..65535) v else null
    }

    // ----------------------------------------------------------- json helpers

    private fun JsonObject.string(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull ?: ""

    private fun JsonObject.stringList(key: String): List<String> = when (val el = this[key]) {
        is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }.filter { it.isNotEmpty() }
        is JsonPrimitive -> splitList(el.contentOrNull.orEmpty())
        else -> emptyList()
    }

    private fun splitList(raw: String): List<String> =
        raw.split(',', '\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }

    private fun firstHost(host: String): String =
        host.split(',').asSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    private fun cleanName(raw: String): String = raw.replace('\r', ' ').replace('\n', ' ').trim()

    private fun stripBrackets(host: String): String =
        if (host.length >= 2 && host.startsWith("[") && host.endsWith("]")) host.substring(1, host.length - 1) else host

    private fun isTruthy(raw: String?): Boolean {
        val v = raw?.trim()?.lowercase() ?: return false
        return v == "1" || v == "true"
    }

    private fun parsePositiveInt(raw: String?): Int? = raw?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    // ------------------------------------------------------------- base64/url

    /**
     * 整段 Base64 订阅解码：文本中完全没有 "://" 时，尝试把整段文本当作 base64 解码；
     * 解码结果包含 "://" 才采用，否则按普通文本处理。
     */
    private fun decodePayloadIfNeeded(text: String): String {
        if (text.contains("://")) return text
        val decoded = decodeBase64(text)?.let { String(it, Charsets.UTF_8) }
        if (decoded != null && decoded.contains("://")) return decoded
        return text
    }

    /**
     * 纯 Kotlin Base64 解码：兼容标准字母表与 URL-safe 字母表、带或不带 '=' 填充、
     * 任意空白字符（MIME 换行）以及两者混用；非法字符返回 null。
     * 不依赖 java.util.Base64（Android API 26+）或 android.util.Base64，minSdk 24 也可用。
     */
    private fun decodeBase64(input: String): ByteArray? {
        val filtered = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                ' ', '\t', '\r', '\n', '\u000B', '\u000C', '=' -> {}
                else -> filtered.append(ch)
            }
        }
        val s = filtered.toString()
        if (s.isEmpty()) return ByteArray(0)
        if (s.length % 4 == 1) return null
        val out = ByteArray(s.length * 3 / 4)
        var acc = 0
        var bits = 0
        var idx = 0
        for (ch in s) {
            val v = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in 'a'..'z' -> ch.code - 'a'.code + 26
                in '0'..'9' -> ch.code - '0'.code + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> return null
            }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[idx++] = ((acc shr bits) and 0xFF).toByte()
            }
        }
        return out.copyOf(idx)
    }

    /** 百分号解码（UTF-8）。[plusAsSpace] 为 true 时 '+' 解码为空格（查询串与节点名）。 */
    private fun urlDecode(input: String, plusAsSpace: Boolean): String {
        if (input.isEmpty()) return ""
        if (!input.contains('%') && !(plusAsSpace && input.contains('+'))) return input
        val out = ByteArrayOutputStream(input.length + 8)
        var i = 0
        val n = input.length
        while (i < n) {
            val c = input[i]
            if (c == '%' && i + 2 < n) {
                val hi = hexValue(input[i + 1])
                val lo = hexValue(input[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (c == '+' && plusAsSpace) {
                out.write(' '.code)
                i++
                continue
            }
            val cp = Character.codePointAt(input, i)
            val charCount = Character.charCount(cp)
            val chunk = input.substring(i, i + charCount).toByteArray(Charsets.UTF_8)
            out.write(chunk, 0, chunk.size)
            i += charCount
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c.code - '0'.code
        in 'a'..'f' -> c.code - 'a'.code + 10
        in 'A'..'F' -> c.code - 'A'.code + 10
        else -> -1
    }

    // ---------------------------------------------------------------- profile

    private fun makeProfile(
        subscriptionId: String?,
        link: String,
        name: String,
        type: String,
        server: String,
        port: Int,
        outbound: JsonObject,
    ): Profile {
        val id = if (subscriptionId != null) "sub-" + sha1Hex("$subscriptionId|$link").take(16) else newId()
        return Profile(
            id = id,
            name = name,
            type = type,
            server = server,
            port = port,
            outboundJson = outbound.toString(),
            shareLink = link,
            subscriptionId = subscriptionId,
        )
    }

    private fun sha1Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val digits = "0123456789abcdef"
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(digits[v ushr 4]).append(digits[v and 0x0F])
        }
        return sb.toString()
    }

    private fun abbreviate(text: String, max: Int = 72): String =
        if (text.length <= max) text else text.take(max - 3) + "..."

    // --------------------------------------------------------------- constants

    private val VMESS_SECURITY_VALUES = setOf(
        "auto", "none", "zero", "aes-128-gcm", "chacha20-poly1305", "aes-128-ctr", "aes-128-cfb",
    )
    private val HYSTERIA2_OBFS_TYPES = setOf("salamander", "gecko")
    private val TUIC_CONGESTION_CONTROLS = setOf("cubic", "new_reno", "bbr")
    private val TUIC_UDP_RELAY_MODES = setOf("native", "quic")
}
