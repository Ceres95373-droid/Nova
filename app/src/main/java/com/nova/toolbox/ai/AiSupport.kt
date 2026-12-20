package com.nova.toolbox.ai

import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.DEFAULT_SYSTEM_PROMPT
import com.nova.toolbox.data.NovaRepository
import com.nova.toolbox.data.modeLabel
import com.nova.toolbox.engine.EngineController
import com.nova.toolbox.engine.EngineStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Shared helpers for the Nova AI layer: lenient JSON parsing, error extraction,
 * secret masking, provider readiness checks and the live state summary that is
 * appended to the system prompt on every model call.
 */

/** Lenient JSON parser used for API responses, streamed tool arguments and tool args. */
internal val AiJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/** AI-layer failure whose message is already a readable (Chinese) explanation. */
internal class AiException(message: String) : Exception(message)

/**
 * Thrown by tool argument / validation helpers. [NovaToolExecutor.execute] turns it
 * into a `"错误：..."` result string instead of propagating it to the model loop.
 */
internal class ToolArgumentException(message: String) : Exception(message)

// ------------------------------------------------------------------- JSON accessors

internal fun JsonObject.aiString(key: String): String? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    val p = el as? JsonPrimitive ?: return null
    return p.contentOrNull
}

internal fun JsonObject.aiInt(key: String): Int? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    val p = el as? JsonPrimitive ?: return null
    return p.intOrNull ?: p.contentOrNull?.trim()?.toIntOrNull()
}

internal fun JsonObject.aiBool(key: String): Boolean? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    val p = el as? JsonPrimitive ?: return null
    p.booleanOrNull?.let { return it }
    return when (p.contentOrNull?.trim()?.lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> null
    }
}

/** Normalises an arbitrary LLM tool-arguments value into a JSON object. Never throws. */
internal fun aiParseArgumentsObject(raw: String): JsonObject {
    val t = raw.trim()
    if (t.isEmpty()) return JsonObject(emptyMap())
    val el = runCatching { AiJson.parseToJsonElement(t) }.getOrNull() ?: return JsonObject(emptyMap())
    if (el is JsonObject) return el
    if (el is JsonPrimitive && el.isString) {
        // Some providers double-encode tool arguments as a JSON string.
        val inner = runCatching { AiJson.parseToJsonElement(el.content) }.getOrNull()
        if (inner is JsonObject) return inner
    }
    return JsonObject(emptyMap())
}

/** Canonical string form of tool arguments (always a valid JSON object string). */
internal fun aiNormalizeArguments(raw: String): String = aiParseArgumentsObject(raw).toString()

// -------------------------------------------------------------------- text utilities

internal fun aiTruncate(text: String, max: Int): String {
    val t = text.trim()
    if (t.length <= max) return t
    if (max <= 1) return t.take(max)
    return t.take(max - 1).trimEnd() + "…"
}

/** Collapses all whitespace runs into single spaces and truncates. */
internal fun aiSingleLine(text: String, max: Int): String =
    aiTruncate(text.replace(Regex("\\s+"), " "), max)

/** Extracts a human-readable message from an API error element (string/object/array). */
internal fun aiErrorMessageFromElement(element: JsonElement?): String? {
    if (element == null || element is JsonNull) return null
    if (element is JsonPrimitive) {
        return element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }
    if (element is JsonArray) {
        for (item in element) {
            aiErrorMessageFromElement(item)?.let { return it }
        }
        return null
    }
    if (element !is JsonObject) return null
    element.aiString("message")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    for (key in listOf("error", "error_description", "detail", "details", "msg", "reason", "blockReasonMessage", "blockReason")) {
        val value = element[key] ?: continue
        if (value is JsonNull) continue
        val nested = aiErrorMessageFromElement(value)
        if (!nested.isNullOrBlank()) return nested
    }
    return null
}

/** Parses an HTTP error body and extracts a readable message when it is JSON. */
internal fun aiExtractErrorMessage(rawBody: String): String? {
    val t = rawBody.trim()
    if (t.isEmpty()) return null
    val el = runCatching { AiJson.parseToJsonElement(t) }.getOrNull() ?: return null
    return aiErrorMessageFromElement(el)
}

// -------------------------------------------------------------------- secret masking

private val AiSecretTokenRegex = Regex("(?i)\\b(?:sk|pk|rk|key|token|secret)-[A-Za-z0-9_\\-]{8,}")
private val AiBearerTokenRegex = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=\\-]{8,}")
private val AiGoogleKeyRegex = Regex("\\bAIza[0-9A-Za-z_\\-]{16,}")

/**
 * Masks secrets that an upstream error body might echo back (the provider's own
 * key as well as common key shapes). Error texts get persisted into chat history,
 * so they must never carry credentials.
 */
internal fun aiMaskSecrets(text: String, apiKey: String): String {
    var out = text
    val key = apiKey.trim()
    if (key.length >= 6) out = out.replace(key, "***")
    out = AiSecretTokenRegex.replace(out, "***")
    out = AiBearerTokenRegex.replace(out, "Bearer ***")
    out = AiGoogleKeyRegex.replace(out, "***")
    return out
}

// ------------------------------------------------------------------ engine / prompt

internal fun aiEngineStatusLabel(status: EngineStatus): String = when (status) {
    EngineStatus.STARTED -> "已连接"
    EngineStatus.STARTING -> "正在连接"
    EngineStatus.STOPPING -> "正在断开"
    EngineStatus.STOPPED -> "未连接"
}

/** Validates that a provider is usable and throws a readable Chinese explanation otherwise. */
internal fun aiRequireProviderReady(provider: AiProvider?) {
    if (provider == null) {
        throw AiException("还没有配置 AI 服务商，请先在「AI 服务商」设置中添加并选择一个服务商")
    }
    val name = provider.name.ifBlank { "当前服务商" }
    if (provider.baseUrl.isBlank()) {
        throw AiException("请先在 AI 服务商设置中填写 $name 的接口地址")
    }
    if (provider.apiKey.isBlank()) {
        throw AiException("请先在 AI 服务商设置中填写 $name 的 API Key")
    }
    if (provider.model.isBlank()) {
        throw AiException("请先在 AI 服务商设置中填写 $name 的模型名称")
    }
}

/** System prompt = user-configured prompt + a compact live state summary (no secrets). */
internal fun aiBuildSystemPrompt(basePrompt: String, stateSummary: String): String {
    val base = basePrompt.trim().ifEmpty { DEFAULT_SYSTEM_PROMPT }
    return base + "\n\n" + stateSummary
}

/**
 * One-line live state summary injected into every model call, e.g.
 * `[当前 Nova 状态] VPN: 已连接（节点: 香港 01） | 当前节点: 香港 01 | 路由模式: 规则 | ...`.
 * Deliberately contains no credentials or API keys.
 */
internal fun aiStateSummary(repo: NovaRepository, engine: EngineController, toolNames: List<String>): String {
    val data = repo.data.value
    val s = data.settings
    val st = engine.state.value
    val active = data.profiles.firstOrNull { it.id == s.activeProfileId }
    val sb = StringBuilder("[当前 Nova 状态] ")
    sb.append("VPN: ").append(aiEngineStatusLabel(st.status))
    val nodeName = st.profileName.trim().ifEmpty { active?.name?.trim().orEmpty() }
    if (st.isActive && nodeName.isNotEmpty()) {
        sb.append("（节点: ").append(nodeName.take(40)).append("）")
    }
    st.error?.trim()?.takeIf { it.isNotEmpty() }?.let { err ->
        sb.append("（错误: ").append(aiSingleLine(err, 80)).append("）")
    }
    sb.append(" | 当前节点: ").append(active?.name?.trim()?.take(40)?.ifEmpty { null } ?: "未选择")
    sb.append(" | 路由模式: ").append(modeLabel(s.mode))
    sb.append(" | 最终出站: ").append(if (s.finalOutbound == "direct") "直连" else "代理")
    sb.append(" | 路由规则: ").append(s.rules.size).append(" 条（启用 ")
        .append(s.rules.count { it.enabled }).append(" 条）")
    sb.append(" | DNS: ").append(s.dns.final.ifBlank { "未设置" })
        .append("（").append(s.dns.servers.size).append(" 台服务器, ")
        .append(s.dns.rules.size).append(" 条规则）")
    sb.append(" | 节点数: ").append(data.profiles.size)
    sb.append(" | 可用工具: ").append(toolNames.joinToString(", "))
    return sb.toString()
}
