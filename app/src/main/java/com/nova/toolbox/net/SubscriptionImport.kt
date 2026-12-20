package com.nova.toolbox.net

import com.nova.toolbox.data.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.security.MessageDigest

/**
 * One entry point for subscription payloads. Providers return either:
 *  - a list of share links (plain or Base64), handled by [ShareLinkParser], or
 *  - a complete sing-box JSON profile (e.g. `?flag=sing-box`), where real proxy
 *    nodes live in `outbounds` next to selector/urltest groups. The JSON form
 *    is converted into Nova [Profile]s by keeping every outbound that has a
 *    server + port and dropping group/pseudo outbounds.
 */
object SubscriptionImport {

    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    private val NON_NODE_TYPES = setOf(
        "selector", "urltest", "direct", "block", "dns",
    )

    /** True for a single http(s) URL that looks like a subscription address rather than an HTTP proxy node. */
    fun looksLikeSubscriptionUrl(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (trimmed.contains('@')) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        return !uri.host.isNullOrBlank()
    }

    fun subscriptionNameFromUrl(url: String): String {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.removePrefix("www.").orEmpty()
        return if (host.isBlank()) "新订阅" else host
    }

    /**
     * Parses fetched subscription content. Never throws: malformed JSON falls
     * back to the share-link parser and any errors are reported in the result.
     */
    fun parse(content: String, subscriptionId: String): ShareLinkParser.ParseResult {
        val clean = content.replace("\uFEFF", "").trim()
        if (clean.isEmpty()) return ShareLinkParser.ParseResult(emptyList(), listOf("订阅内容为空"))
        if (clean.startsWith("{")) {
            val singBox = runCatching { parseSingBoxJson(clean, subscriptionId) }.getOrNull()
            if (singBox != null) return singBox
        }
        return ShareLinkParser.parse(content, subscriptionId)
    }

    private fun parseSingBoxJson(content: String, subscriptionId: String): ShareLinkParser.ParseResult? {
        val root = runCatching { json.parseToJsonElement(content) as? JsonObject }.getOrNull() ?: return null
        val outbounds = root["outbounds"] as? JsonArray ?: return null
        val profiles = ArrayList<Profile>()
        val errors = ArrayList<String>()
        var skippedGroups = 0
        var skippedDuplicates = 0
        val seen = HashSet<String>()
        outbounds.forEachIndexed { index, element ->
            val obj = element as? JsonObject ?: return@forEachIndexed
            val type = obj.string("type").lowercase()
            if (type.isBlank() || type in NON_NODE_TYPES) {
                skippedGroups++
                return@forEachIndexed
            }
            val server = obj.string("server")
            val port = obj.int("server_port")
            if (server.isBlank() || port !in 1..65535) {
                skippedGroups++
                return@forEachIndexed
            }
            val tag = obj.string("tag").trim()
            val name = tag.ifBlank { "$type $server:$port" }.take(120)
            val key = "$type|$server|$port|$tag"
            if (!seen.add(key)) {
                skippedDuplicates++
                return@forEachIndexed
            }
            val outbound = buildJsonObject {
                for ((k, v) in obj) {
                    if (k != "tag") put(k, v)
                }
                put("tag", JsonPrimitive("proxy"))
            }
            val idSeed = "$subscriptionId|$index|$key"
            val id = "sub-" + sha1Hex(idSeed).take(16)
            profiles.add(
                Profile(
                    id = id,
                    name = name,
                    type = type,
                    server = server,
                    port = port,
                    outboundJson = outbound.toString(),
                    shareLink = "",
                    subscriptionId = subscriptionId,
                    group = "订阅",
                ),
            )
        }
        if (profiles.isEmpty()) {
            errors.add("订阅是 sing-box 配置，但里面没有可用的代理节点（可能只有策略组）")
        } else if (skippedDuplicates > 0) {
            errors.add("已跳过 $skippedDuplicates 个重复节点")
        }
        return ShareLinkParser.ParseResult(profiles, errors)
    }

    private fun JsonObject.string(key: String): String {
        val el = this[key] as? JsonPrimitive ?: return ""
        return el.contentOrNull ?: ""
    }

    private fun JsonObject.int(key: String): Int {
        val el = this[key] as? JsonPrimitive ?: return 0
        return el.intOrNull ?: el.contentOrNull?.trim()?.toIntOrNull() ?: 0
    }

    private fun sha1Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) out.append(String.format("%02x", b.toInt() and 0xff))
        return out.toString()
    }
}

/** Also expose the subscription-aware parser through [ShareLinkParser] for callers that only hold that object. */
fun ShareLinkParser.parseSubscription(content: String, subscriptionId: String): ShareLinkParser.ParseResult =
    SubscriptionImport.parse(content, subscriptionId)
