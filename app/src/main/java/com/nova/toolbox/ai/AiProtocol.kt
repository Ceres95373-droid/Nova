package com.nova.toolbox.ai

import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.AiSettings
import com.nova.toolbox.data.ChatMessage
import com.nova.toolbox.data.ToolCall
import com.nova.toolbox.data.supportsAnthropicThinking
import com.nova.toolbox.data.supportsAnthropicAdaptiveEffort
import com.nova.toolbox.data.supportsOpenAiReasoningEffort
import com.nova.toolbox.data.openAiSupportsNoEffort
import com.nova.toolbox.data.geminiUsesThinkingLevel
import com.nova.toolbox.engine.ControlPlaneNetwork
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.SocketFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Provider protocol layer for Nova AI.
 *
 * Three wire protocols are supported:
 *  - `openai`    OpenAI-compatible chat completions (SSE streaming, tool calling)
 *  - `anthropic` Anthropic Messages API (non-streaming, tool use blocks)
 *  - `gemini`    Google Gemini generateContent REST API (non-streaming, functionCall parts)
 *
 * All network I/O runs through [aiExecute], which performs the OkHttp call on the
 * OkHttp dispatcher and wires coroutine cancellation to `Call.cancel()`, so
 * stopping a request aborts the socket immediately. Nothing here touches chat
 * state; callbacks only report streamed text through `onText`.
 */

/** Result of a single model call: assistant text (possibly empty) plus requested tool calls. */
internal data class AiModelReply(
    val text: String,
    val toolCalls: List<ToolCall>,
    val rawContent: String = "",
    val reasoningContent: String = "",
)

internal object AiHttp {
    /** Normal system networking: follows the active VPN / underlying network like any other app. */
    val plainClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Direct control-plane path that bypasses Nova's own VPN (protect + bind to underlying network).
     * Kept as a fallback: on some OEMs binding a protected socket to the underlying cellular network
     * can black-hole traffic, in which case the normal plainClient path works instead.
     */
    val protectedClient: OkHttpClient by lazy {
        plainClient.newBuilder()
            .socketFactory(ControlPlaneSocketFactory())
            .dns(ControlPlaneDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /** Backwards-compatible alias. */
    val client: OkHttpClient get() = plainClient

    /** Drops pooled sockets, e.g. after a tool toggled the VPN (old connections may be stale). */
    fun evictAll() {
        runCatching { plainClient.connectionPool.evictAll() }
        runCatching { protectedClient.connectionPool.evictAll() }
    }
}

/**
 * Creates OkHttp sockets that are protected from Nova's VPN and bound to the underlying
 * network (when the VPN service is alive). No-op while the VPN is stopped.
 */
private class ControlPlaneSocketFactory : SocketFactory() {
    private val delegate: SocketFactory = SocketFactory.getDefault()

    private fun prepared(socket: Socket): Socket {
        // Protect only: no bindSocket to the underlying network (caused black-hole hangs on some phones).
        ControlPlaneNetwork.protectOnly(socket)
        return socket
    }

    override fun createSocket(): Socket = prepared(delegate.createSocket())
    override fun createSocket(host: String?, port: Int): Socket = prepared(delegate.createSocket(host, port))
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        prepared(delegate.createSocket(host, port, localHost, localPort))
    override fun createSocket(host: InetAddress?, port: Int): Socket = prepared(delegate.createSocket(host, port))
    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        prepared(delegate.createSocket(address, port, localAddress, localPort))
}

private val ControlPlaneDns = object : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = ControlPlaneNetwork.resolveDirect(hostname)
        if (addresses.isEmpty()) throw UnknownHostException("No address for $hostname")
        return addresses.toList()
    }
}

private val AiJsonMediaType = "application/json; charset=utf-8".toMediaType()

/** Separator used to carry a Gemini thoughtSignature inside a [ToolCall.id]. */
private const val AI_GEMINI_SIG_SEPARATOR = "|sig|"

private val AI_GEMINI_BLOCK_FINISH_REASONS = setOf(
    "SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY",
    "IMAGE_PROHIBITED_CONTENT", "IMAGE_RECITATION",
)

/** Keys of JSON Schema that Gemini function declarations reject. */
private val AI_GEMINI_UNSUPPORTED_SCHEMA_KEYS = setOf(
    "\$schema", "additionalProperties", "default", "title", "examples", "example",
    "exclusiveMinimum", "exclusiveMaximum", "const", "\$defs", "definitions",
    "patternProperties", "dependencies", "additionalItems", "minProperties", "maxProperties",
    "uniqueItems", "multipleOf", "if", "then", "else", "not", "propertyNames", "contentMediaType",
)

// ============================================================================ public

/**
 * Performs one model call for the active provider. [history] is the persistent chat
 * (including the newest user message); it is sanitised and converted to the
 * provider's wire format. [onText] receives the accumulated assistant text of this
 * call whenever it grows (only for the OpenAI streaming path in practice).
 */
internal suspend fun aiCallModel(
    provider: AiProvider,
    settings: AiSettings,
    systemPrompt: String,
    history: List<ChatMessage>,
    tools: List<NovaTool>,
    onText: (String) -> Unit,
    onReasoning: (String) -> Unit = {},
    /** "plain" = normal system networking (through active VPN), "protected" = bypass VPN. */
    networkMode: String = "plain",
): AiModelReply {
    aiRequireProviderReady(provider)
    val cleaned = aiSanitizeHistory(history)
    val temperature = settings.temperature
    val reasoning = settings.reasoningLevel.lowercase().let { if (it in setOf("off", "low", "medium", "high")) it else "auto" }
    return when (aiProviderKind(provider)) {
        "openai" -> callOpenAi(provider, temperature, systemPrompt, cleaned, tools, reasoning, onText, onReasoning, networkMode)
        "anthropic" -> callAnthropic(provider, temperature, systemPrompt, cleaned, tools, reasoning, onText, networkMode)
        "gemini" -> callGemini(provider, temperature, systemPrompt, cleaned, tools, reasoning, onText, networkMode)
        else -> throw AiException(
            "不支持的接口类型「${provider.kind}」；请在 AI 服务商设置中把接口类型改为 OpenAI 兼容、Anthropic 或 Gemini",
        )
    }
}

/**
 * Tiny non-streaming connectivity test for the provider dialog: sends "请回复 OK"
 * with a very small output limit and returns the trimmed reply. Does not touch chat
 * or busy state. Safe to call from any dispatcher; throws [AiException] with a
 * readable Chinese message on failure.
 */
internal suspend fun aiTestProvider(provider: AiProvider): String {
    aiRequireProviderReady(provider)
    val model = provider.model.trim()
    val apiKey = provider.apiKey.trim()
    val reply: AiModelReply = when (aiProviderKind(provider)) {
        "openai" -> {
            val body = buildJsonObject {
                put("model", model)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", "请回复 OK")
                    })
                })
                put("max_tokens", 16)
                put("temperature", 0.0)
                val testModel = model.lowercase(Locale.ROOT)
                if (testModel.startsWith("deepseek") && !testModel.contains("reasoner") && !testModel.contains("r1")) {
                    // DeepSeek V4 defaults to thinking-high; a 16-token connectivity probe would
                    // otherwise spend its whole budget on reasoning_content and look broken.
                    put("thinking", buildJsonObject { put("type", "disabled") })
                }
                put("stream", false)
            }
            val request = aiRequest(aiOpenAiUrl(provider.baseUrl))
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody(AiJsonMediaType))
                .build()
            aiExecute(provider, request) { resp ->
                parseOpenAiBodyText(provider, resp.body?.string().orEmpty()) { }
            }
        }

        "anthropic" -> {
            val body = buildJsonObject {
                put("model", model)
                put("max_tokens", 16)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", "请回复 OK")
                    })
                })
                put("temperature", 0.0)
                put("stream", false)
            }
            val request = aiRequest(aiAnthropicUrl(provider.baseUrl))
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody(AiJsonMediaType))
                .build()
            aiExecute(provider, request) { resp ->
                handleJsonReply(provider, resp, { }) { obj -> parseAnthropicJson(provider, obj) }
            }
        }

        "gemini" -> {
            val body = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", "请回复 OK") })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("maxOutputTokens", 16)
                    put("temperature", 0.0)
                })
            }
            val request = aiRequest(aiGeminiUrl(provider.baseUrl, model))
                .header("x-goog-api-key", apiKey)
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody(AiJsonMediaType))
                .build()
            aiExecute(provider, request) { resp ->
                handleJsonReply(provider, resp, { }) { obj -> parseGeminiJson(provider, obj) }
            }
        }

        else -> throw AiException(
            "不支持的接口类型「${provider.kind}」；请在 AI 服务商设置中把接口类型改为 OpenAI 兼容、Anthropic 或 Gemini",
        )
    }
    return reply.text.trim()
}

// ============================================================================ helpers

internal fun aiProviderKind(provider: AiProvider): String =
    provider.kind.trim().lowercase(Locale.ROOT).ifEmpty { "openai" }

// ---------------------------------------------------------------------------- URLs

internal fun aiOpenAiUrl(rawBaseUrl: String): String {
    val base = rawBaseUrl.trim().trimEnd('/')
    if (base.isEmpty()) throw AiException("接口地址为空，请在 AI 服务商设置中填写接口地址")
    if (base.lowercase(Locale.ROOT).endsWith("/chat/completions")) return base
    return "$base/chat/completions"
}

internal fun aiAnthropicUrl(rawBaseUrl: String): String {
    val base = rawBaseUrl.trim().trimEnd('/')
    if (base.isEmpty()) throw AiException("接口地址为空，请在 AI 服务商设置中填写接口地址")
    val lower = base.lowercase(Locale.ROOT)
    return when {
        lower.endsWith("/messages") -> base
        lower.endsWith("/v1") -> "$base/messages"
        else -> "$base/v1/messages"
    }
}

internal fun aiGeminiUrl(rawBaseUrl: String, rawModel: String): String {
    val base = rawBaseUrl.trim().trimEnd('/')
    if (base.isEmpty()) throw AiException("接口地址为空，请在 AI 服务商设置中填写接口地址")
    if (base.contains(":generateContent")) return base
    val model = rawModel.trim().removePrefix("models/").trim()
    if (model.isEmpty()) throw AiException("模型名称为空，请在 AI 服务商设置中填写模型名称")
    val encoded = URLEncoder.encode(model, "UTF-8").replace("+", "%20")
    val lower = base.lowercase(Locale.ROOT)
    return when {
        lower.endsWith("/v1beta") || lower.endsWith("/v1") || lower.endsWith("/v1alpha") ->
            "$base/models/$encoded:generateContent"
        lower.endsWith("/models") -> "$base/$encoded:generateContent"
        else -> "$base/v1beta/models/$encoded:generateContent"
    }
}

private fun aiRequest(url: String): Request.Builder {
    val httpUrl = url.toHttpUrlOrNull()
        ?: throw AiException("接口地址无效：${aiTruncate(url, 120)}（需以 http:// 或 https:// 开头且格式正确）")
    return Request.Builder().url(httpUrl).header("Content-Type", "application/json")
}

// ------------------------------------------------------------------- HTTP execution

/**
 * Enqueues [request] and awaits the parsed reply. Cancellation of the calling
 * coroutine cancels the underlying OkHttp call. HTTP errors, I/O failures and
 * parse failures are surfaced as [AiException] with readable messages.
 */
private suspend fun aiExecute(
    provider: AiProvider,
    request: Request,
    networkMode: String = "plain",
    parser: (Response) -> AiModelReply,
): AiModelReply = suspendCancellableCoroutine { cont ->
    val client = if (networkMode == "protected") AiHttp.protectedClient else AiHttp.plainClient
    val call = client.newCall(request)
    cont.invokeOnCancellation { runCatching { call.cancel() } }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(aiNetworkException(provider, e))
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                response.use { resp ->
                    if (!resp.isSuccessful) throw aiHttpError(provider, resp)
                    val reply = parser(resp)
                    if (cont.isActive) cont.resume(reply)
                }
            } catch (t: Throwable) {
                if (cont.isActive) {
                    cont.resumeWithException(
                        when (t) {
                            is AiException -> t
                            is IOException -> aiNetworkException(provider, t)
                            else -> AiException(
                                "${provider.name} 返回了无法解析的响应：${aiSingleLine(t.message ?: t.javaClass.simpleName, 200)}",
                            )
                        },
                    )
                }
            }
        }
    })
}

private fun aiHttpError(provider: AiProvider, response: Response): AiException {
    val raw = runCatching { response.body?.string() }.getOrNull().orEmpty()
    val extracted = aiExtractErrorMessage(raw) ?: aiSingleLine(raw, 400)
    val clean = aiMaskSecrets(aiSingleLine(extracted, 400), provider.apiKey)
    val suffix = if (clean.isBlank()) "" else "：$clean"
    return AiException("${provider.name} 请求失败（HTTP ${response.code}）$suffix")
}

private fun aiNetworkException(provider: AiProvider, e: IOException): AiException {
    val raw = (e.message ?: "").trim()
    val reason = when (e) {
        is SocketTimeoutException -> "请求超时"
        is UnknownHostException -> "无法解析接口域名（请检查网络或接口地址）"
        is ConnectException -> "无法建立连接（请检查网络、接口地址或端口）"
        is SSLException -> "TLS/SSL 握手失败"
        else -> "网络请求失败"
    }
    val detail = aiSingleLine(raw, 160)
    val message = if (detail.isEmpty()) "${provider.name} $reason" else "${provider.name} $reason：$detail"
    return AiException(aiMaskSecrets(message, provider.apiKey))
}

/** Reads a JSON response body for a non-streaming provider and turns it into a reply. */
private fun handleJsonReply(
    provider: AiProvider,
    response: Response,
    onText: (String) -> Unit,
    parse: (JsonObject) -> AiModelReply,
): AiModelReply {
    val raw = response.body?.string().orEmpty().trim()
    if (raw.isEmpty()) throw AiException("${provider.name} 返回了空响应")
    val obj = runCatching { AiJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        ?: throw AiException("${provider.name} 返回了无法解析的响应：${aiSingleLine(raw, 300)}")
    val reply = parse(obj)
    if (reply.text.isNotEmpty()) onText(reply.text)
    return reply
}

// ============================================================================ history

/**
 * Turns the persistent chat into a wire-consistent history that every provider can
 * accept, even if the stored history was truncated by the chat limit or a turn was
 * interrupted mid tool-call:
 *  - error bubbles are skipped (they are UI diagnostics, not model output);
 *  - assistant tool calls are only kept when at least one matching tool result
 *    directly follows; missing results are synthesised as error results;
 *  - tool messages without a preceding matching assistant tool call are dropped.
 */
internal fun aiSanitizeHistory(messages: List<ChatMessage>): List<ChatMessage> {
    val out = ArrayList<ChatMessage>()
    var i = 0
    while (i < messages.size) {
        val m = messages[i]
        when (m.role) {
            "user" -> {
                if (m.content.isNotBlank()) out.add(m)
                i++
            }

            "assistant" -> {
                if (m.error) {
                    i++
                } else if (m.toolCalls.isEmpty()) {
                    if (m.content.isNotBlank()) out.add(m)
                    i++
                } else {
                    val calls = m.toolCalls
                        .mapIndexed { idx, c ->
                            if (c.id.isBlank()) c.copy(id = "call_${idx}_${c.name.ifBlank { "tool" }}") else c
                        }
                        .filter { it.name.isNotBlank() }
                        .distinctBy { it.id }
                    val callIds = calls.map { it.id }.toSet()
                    val following = LinkedHashMap<String, ChatMessage>()
                    var j = i + 1
                    while (j < messages.size && messages[j].role == "tool") {
                        val t = messages[j]
                        val id = t.toolCallId
                        if (id != null && id in callIds && id !in following) following[id] = t
                        j++
                    }
                    if (calls.isEmpty()) {
                        if (m.content.isNotBlank()) out.add(m.copy(toolCalls = emptyList()))
                    } else if (following.isEmpty()) {
                        // Interrupted before any tool result was stored: keep the text only.
                        if (m.content.isNotBlank()) out.add(m.copy(toolCalls = emptyList()))
                    } else {
                        out.add(m.copy(toolCalls = calls))
                        for (c in calls) {
                            val r = following[c.id]
                            if (r != null) {
                                out.add(
                                    r.copy(
                                        toolCallId = c.id,
                                        toolName = r.toolName?.takeIf { it.isNotBlank() } ?: c.name,
                                        content = r.content.ifBlank { "（工具没有返回内容）" },
                                    ),
                                )
                            } else {
                                out.add(
                                    ChatMessage(
                                        role = "tool",
                                        content = "错误：工具调用没有返回结果（可能被中断）",
                                        toolCallId = c.id,
                                        toolName = c.name,
                                        error = true,
                                    ),
                                )
                            }
                        }
                    }
                    i = j
                }
            }

            else -> i++ // orphan tool messages (or unknown roles) are skipped
        }
    }
    return out
}

// ============================================================================ OpenAI

private suspend fun callOpenAi(
    provider: AiProvider,
    temperature: Double,
    systemPrompt: String,
    history: List<ChatMessage>,
    tools: List<NovaTool>,
    reasoning: String,
    onText: (String) -> Unit,
    onReasoning: (String) -> Unit = {},
    networkMode: String = "plain",
): AiModelReply {
    val modelLower = provider.model.trim().lowercase()
    // DeepSeek V4 hybrid models default to thinking-high when no `thinking` field is sent.
    // Detect them by model id as well as base URL so DeepSeek models behind an OpenAI-compatible
    // relay/gateway (e.g. a custom domain) also honour the off/low/medium/high setting.
    // deepseek-reasoner / R1 are always-thinking models and do not accept the toggle.
    val isDeepSeekHybrid = (provider.baseUrl.lowercase().contains("deepseek") || modelLower.startsWith("deepseek")) &&
        !modelLower.contains("reasoner") && !modelLower.contains("r1")
    val deepSeekThinking = reasoning != "auto" && isDeepSeekHybrid
    val effort = reasoning != "auto" && !deepSeekThinking && supportsOpenAiReasoningEffort(provider.model)
    val body = buildJsonObject {
        put("model", provider.model.trim())
        put("messages", buildOpenAiMessages(history, systemPrompt))
        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                for (tool in tools) {
                    add(
                        buildJsonObject {
                            put("type", "function")
                            put(
                                "function",
                                buildJsonObject {
                                    put("name", tool.name)
                                    put("description", tool.description)
                                    put("parameters", tool.parameters)
                                },
                            )
                        },
                    )
                }
            })
            put("tool_choice", "auto")
        }
        // Reasoning models on the OpenAI protocol commonly reject custom temperature values.
        if (temperature.isFinite() && !effort) put("temperature", temperature.coerceIn(0.0, 2.0))
        if (deepSeekThinking) {
            put("thinking", buildJsonObject { put("type", if (reasoning == "off") "disabled" else "enabled") })
            // Only send reasoning_effort together with enabled thinking: DeepSeek docs list
            // low/high/max for this field; "none" is NOT a valid value for OpenAI-format
            // reasoning_effort (none belongs to the Anthropic/Responses effort field) and sending
            // it alongside thinking.disabled can make the API ignore the toggle and keep thinking.
            if (reasoning != "off") {
                put("reasoning_effort", when (reasoning) {
                    "low" -> "low"
                    else -> "high"
                })
            }
        }
        if (effort) {
            // GPT-6 / newer GPT-5 accept "none"; o-series only go as low as "low".
            put("reasoning_effort", when {
                reasoning == "off" -> if (openAiSupportsNoEffort(provider.model)) "none" else "low"
                else -> reasoning
            })
        }
        put("stream", true)
    }
    val request = aiRequest(aiOpenAiUrl(provider.baseUrl))
        .header("Authorization", "Bearer ${provider.apiKey.trim()}")
        .header("Accept", "text/event-stream, application/json")
        .post(body.toString().toRequestBody(AiJsonMediaType))
        .build()
    return aiExecute(provider, request, networkMode) { resp -> handleOpenAiResponse(provider, resp, onText, onReasoning) }
}

private fun buildOpenAiMessages(history: List<ChatMessage>, systemPrompt: String): JsonArray = buildJsonArray {
    add(
        buildJsonObject {
            put("role", "system")
            put("content", systemPrompt)
        },
    )
    for (m in history) {
        when (m.role) {
            "user" -> add(
                buildJsonObject {
                    put("role", "user")
                    put("content", m.content)
                },
            )

            "assistant" -> if (m.toolCalls.isEmpty()) {
                add(
                    buildJsonObject {
                        put("role", "assistant")
                        put("content", m.content)
                        if (m.reasoningContent.isNotBlank()) put("reasoning_content", m.reasoningContent)
                    },
                )
            } else {
                add(
                    buildJsonObject {
                        put("role", "assistant")
                        put("content", m.content)
                        // DeepSeek V4 (thinking mode + tools) requires reasoning_content from every
                        // previous assistant turn to be sent back, otherwise it answers HTTP 400.
                        if (m.reasoningContent.isNotBlank()) put("reasoning_content", m.reasoningContent)
                        put("tool_calls", buildJsonArray {
                            for (c in m.toolCalls) {
                                add(
                                    buildJsonObject {
                                        put("id", c.id)
                                        put("type", "function")
                                        put(
                                            "function",
                                            buildJsonObject {
                                                put("name", c.name)
                                                put("arguments", aiNormalizeArguments(c.arguments))
                                            },
                                        )
                                    },
                                )
                            }
                        })
                    },
                )
            }

            "tool" -> add(
                buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", m.toolCallId ?: "")
                    put("content", m.content.ifBlank { "（工具没有返回内容）" })
                },
            )
        }
    }
}

private fun handleOpenAiResponse(
    provider: AiProvider,
    response: Response,
    onText: (String) -> Unit,
    onReasoning: (String) -> Unit = {},
): AiModelReply {
    val body = response.body ?: throw AiException("${provider.name} 返回了空响应")
    val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
    if (!contentType.contains("text/event-stream")) {
        return parseOpenAiBodyText(provider, body.string(), onText)
    }
    // SSE stream: process lines as they arrive.
    val acc = OpenAiStreamAccumulator(provider, onText, onReasoning)
    val source = body.source()
    var sawData = false
    val other = StringBuilder()
    while (true) {
        val line = source.readUtf8Line() ?: break
        val trimmed = line.trim()
        if (trimmed.startsWith("data:")) {
            sawData = true
            if (!acc.feed(trimmed)) break
        } else if (trimmed.isNotEmpty() &&
            !trimmed.startsWith(":") &&
            !trimmed.startsWith("event:") &&
            !trimmed.startsWith("id:") &&
            !trimmed.startsWith("retry:")
        ) {
            // Keep non-SSE lines: some gateways send a plain JSON body even with an SSE content type.
            if (other.length < 200_000) other.append(line).append('\n')
        }
    }
    if (!sawData) {
        val raw = other.toString().trim()
        if (raw.isNotEmpty()) return parseOpenAiBodyText(provider, raw, onText)
    }
    return acc.finish()
}

/** Handles a non-SSE OpenAI response body: either mislabelled SSE text or plain JSON. */
private fun parseOpenAiBodyText(provider: AiProvider, raw: String, onText: (String) -> Unit): AiModelReply {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) throw AiException("${provider.name} 返回了空响应")
    val looksLikeSse = trimmed.lineSequence().any { it.trimStart().startsWith("data:") }
    if (looksLikeSse) {
        val acc = OpenAiStreamAccumulator(provider, onText)
        for (line in trimmed.lineSequence()) {
            if (!acc.feed(line.trim())) break
        }
        return acc.finish()
    }
    val obj = runCatching { AiJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
        ?: throw AiException("${provider.name} 返回了无法解析的响应：${aiSingleLine(trimmed, 300)}")
    return parseOpenAiJson(provider, obj, onText)
}

/** Accumulates a streamed OpenAI chat completion (content deltas + fragmented tool calls). */
private class OpenAiStreamAccumulator(
    private val provider: AiProvider,
    private val onText: (String) -> Unit,
    private val onReasoning: (String) -> Unit = {},
) {
    private class PartialCall {
        var id: String? = null
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    private val text = StringBuilder()
    private val reasoning = StringBuilder()
    private val calls = TreeMap<Int, PartialCall>()

    /** Feeds one SSE line. Returns false when the stream signalled `[DONE]`. */
    fun feed(rawLine: String): Boolean {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith(":") || !line.startsWith("data:")) return true
        val payload = line.substring(5).trim()
        if (payload.isEmpty()) return true
        if (payload == "[DONE]") return false
        val obj = runCatching { AiJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return true
        val err = obj["error"]
        if (err != null && err !is JsonNull) {
            throw AiException("${provider.name} 返回错误：${aiTruncate(aiErrorMessageFromElement(err) ?: err.toString(), 300)}")
        }
        val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return true
        val delta = (choice["delta"] as? JsonObject) ?: (choice["message"] as? JsonObject)
        if (delta != null) {
            val content = aiContentText(delta["content"])
            if (content.isNotEmpty()) {
                text.append(content)
                onText(text.toString())
            }
            val reasoningDelta = aiContentText(delta["reasoning_content"]).ifEmpty { aiContentText(delta["reasoning"]) }
            if (reasoningDelta.isNotEmpty()) {
                reasoning.append(reasoningDelta)
                onReasoning(reasoning.toString())
            }
            val toolCalls = delta["tool_calls"] as? JsonArray
            if (toolCalls != null) {
                for ((pos, el) in toolCalls.withIndex()) {
                    val item = el as? JsonObject ?: continue
                    val index = item.aiInt("index") ?: pos
                    val acc = calls.getOrPut(index) { PartialCall() }
                    val newId = item.aiString("id")?.trim()
                    if (acc.id.isNullOrBlank() && !newId.isNullOrBlank()) acc.id = newId
                    val fn = item["function"] as? JsonObject ?: continue
                    fn.aiString("name")?.let { if (it.isNotEmpty()) acc.name.append(it) }
                    fn.aiString("arguments")?.let { if (it.isNotEmpty()) acc.arguments.append(it) }
                }
            }
        }
        return true
    }

    fun finish(): AiModelReply {
        val toolCalls = ArrayList<ToolCall>()
        var index = 0
        for (p in calls.values) {
            val name = p.name.toString().trim()
            if (name.isEmpty()) continue
            val id = p.id?.takeIf { it.isNotBlank() } ?: "call_${index}_${System.nanoTime()}"
            toolCalls.add(ToolCall(id = id, name = name, arguments = aiNormalizeArguments(p.arguments.toString())))
            index++
        }
        return AiModelReply(text = text.toString().trim(), toolCalls = toolCalls, reasoningContent = reasoning.toString())
    }
}

private fun parseOpenAiJson(provider: AiProvider, obj: JsonObject, onText: (String) -> Unit): AiModelReply {
    val err = obj["error"]
    if (err != null && err !is JsonNull) {
        throw AiException("${provider.name} 返回错误：${aiTruncate(aiErrorMessageFromElement(err) ?: err.toString(), 300)}")
    }
    val choices = obj["choices"] as? JsonArray
    val choice = choices?.firstOrNull() as? JsonObject
        ?: throw AiException("${provider.name} 返回了无法解析的响应（缺少 choices）：${aiSingleLine(obj.toString(), 300)}")
    val message = (choice["message"] as? JsonObject) ?: (choice["delta"] as? JsonObject)
    val text = aiContentText(message?.get("content")).trim()
    val reasoningText = aiContentText(message?.get("reasoning_content")).ifEmpty { aiContentText(message?.get("reasoning")) }
    val toolCalls = ArrayList<ToolCall>()
    val rawCalls = message?.get("tool_calls") as? JsonArray
    if (rawCalls != null) {
        for ((pos, el) in rawCalls.withIndex()) {
            val item = el as? JsonObject ?: continue
            val fn = item["function"] as? JsonObject ?: continue
            val name = fn.aiString("name")?.trim().orEmpty()
            if (name.isEmpty()) continue
            val id = item.aiString("id")?.trim()?.takeIf { it.isNotEmpty() } ?: "call_${pos}_${System.nanoTime()}"
            toolCalls.add(ToolCall(id = id, name = name, arguments = aiNormalizeArguments(fn.aiString("arguments").orEmpty())))
        }
    }
    if (toolCalls.isEmpty()) {
        // Legacy single `function_call` shape emitted by some OpenAI-compatible servers.
        val legacy = message?.get("function_call") as? JsonObject
        val legacyName = legacy?.aiString("name")?.trim().orEmpty()
        if (legacyName.isNotEmpty()) {
            toolCalls.add(
                ToolCall(
                    id = "call_${System.nanoTime()}",
                    name = legacyName,
                    arguments = aiNormalizeArguments(legacy?.aiString("arguments").orEmpty()),
                ),
            )
        }
    }
    if (text.isNotEmpty()) onText(text)
    return AiModelReply(text = text, toolCalls = toolCalls, reasoningContent = reasoningText)
}

/** Text of an OpenAI `content` field (string or array of text parts). */
private fun aiContentText(el: JsonElement?): String = when (el) {
    null -> ""
    is JsonNull -> ""
    is JsonPrimitive -> if (el.isString) el.content else ""
    is JsonArray -> buildString {
        for (part in el) {
            when (part) {
                is JsonObject -> append(part.aiString("text").orEmpty())
                is JsonPrimitive -> if (part.isString) append(part.content)
                else -> Unit
            }
        }
    }

    else -> ""
}

// ========================================================================= Anthropic

private suspend fun callAnthropic(
    provider: AiProvider,
    temperature: Double,
    systemPrompt: String,
    history: List<ChatMessage>,
    tools: List<NovaTool>,
    reasoning: String,
    onText: (String) -> Unit,
    networkMode: String = "plain",
): AiModelReply {
    val adaptiveEffort: String? = if (reasoning != "auto" && supportsAnthropicAdaptiveEffort(provider.model)) {
        // Claude 5.x / Fable / Mythos adaptive thinking cannot be turned fully off; "关闭" means minimal effort.
        when (reasoning) {
            "off", "low" -> "low"
            "medium" -> "medium"
            else -> "high"
        }
    } else null
    val thinkingBudget: Int? = if (reasoning in setOf("low", "medium", "high") && supportsAnthropicThinking(provider.model)) {
        when (reasoning) {
            "low" -> 1024
            "medium" -> 4096
            else -> 8192
        }
    } else null
    val body = buildJsonObject {
        put("model", provider.model.trim())
        put("max_tokens", if (thinkingBudget != null) thinkingBudget + 4096 else 4096)
        put("system", systemPrompt)
        put("messages", buildAnthropicMessages(history))
        if (thinkingBudget != null) {
            put("thinking", buildJsonObject {
                put("type", "enabled")
                put("budget_tokens", thinkingBudget)
            })
        }
        if (adaptiveEffort != null) {
            put("output_config", buildJsonObject { put("effort", adaptiveEffort) })
        }
        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                for (tool in tools) {
                    add(
                        buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("input_schema", tool.parameters)
                        },
                    )
                }
            })
        }
        if (temperature.isFinite() && thinkingBudget == null && adaptiveEffort == null) put("temperature", temperature.coerceIn(0.0, 1.0))
        put("stream", false)
    }
    val request = aiRequest(aiAnthropicUrl(provider.baseUrl))
        .header("x-api-key", provider.apiKey.trim())
        .header("anthropic-version", "2023-06-01")
        .header("Accept", "application/json")
        .post(body.toString().toRequestBody(AiJsonMediaType))
        .build()
    return aiExecute(provider, request, networkMode) { resp ->
        handleJsonReply(provider, resp, onText) { obj -> parseAnthropicJson(provider, obj) }
    }
}

/**
 * Converts history to Anthropic `messages`: assistant tool calls become `tool_use`
 * blocks, tool results become `tool_result` blocks inside user content arrays, and
 * adjacent turns with the same role are merged (required by the Messages API).
 */
private fun buildAnthropicMessages(history: List<ChatMessage>): JsonArray {
    val turns = ArrayList<Pair<String, MutableList<JsonObject>>>()
    fun addTurn(role: String, blocks: List<JsonObject>) {
        if (blocks.isEmpty()) return
        val last = turns.lastOrNull()
        if (last != null && last.first == role) {
            last.second.addAll(blocks)
        } else {
            turns.add(role to blocks.toMutableList())
        }
    }

    for (m in history) {
        when (m.role) {
            "user" -> addTurn(
                "user",
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", m.content)
                    },
                ),
            )

            "assistant" -> {
                val blocks = ArrayList<JsonObject>()
                // When extended thinking is enabled Anthropic requires the original
                // thinking/redacted_thinking blocks (with signatures) to be sent back
                // unchanged alongside tool_use in follow-up turns.
                val replayed = if (m.rawContent.isNotBlank() && m.toolCalls.isNotEmpty()) {
                    runCatching { AiJson.parseToJsonElement(m.rawContent) as? JsonArray }.getOrNull()
                        ?.filterIsInstance<JsonObject>()
                        ?.filter { it.aiString("type") in setOf("thinking", "redacted_thinking", "text", "tool_use") }
                } else null
                if (!replayed.isNullOrEmpty()) {
                    blocks.addAll(replayed)
                } else {
                    if (m.content.isNotBlank()) {
                        blocks.add(
                            buildJsonObject {
                                put("type", "text")
                                put("text", m.content)
                            },
                        )
                    }
                    for (c in m.toolCalls) {
                        blocks.add(
                            buildJsonObject {
                                put("type", "tool_use")
                                put("id", c.id)
                                put("name", c.name)
                                put("input", aiParseArgumentsObject(c.arguments))
                            },
                        )
                    }
                }
                addTurn("assistant", blocks)
            }

            "tool" -> addTurn(
                "user",
                listOf(
                    buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", m.toolCallId ?: "")
                        put("content", m.content.ifBlank { "（工具没有返回内容）" })
                        put("is_error", m.error)
                    },
                ),
            )
        }
    }
    if (turns.isNotEmpty() && turns.first().first != "user") {
        turns.add(
            0,
            "user" to mutableListOf(
                buildJsonObject {
                    put("type", "text")
                    put("text", "（继续之前的对话）")
                },
            ),
        )
    }
    return buildJsonArray {
        for ((role, blocks) in turns) {
            add(
                buildJsonObject {
                    put("role", role)
                    put("content", buildJsonArray { blocks.forEach { add(it) } })
                },
            )
        }
    }
}

private fun parseAnthropicJson(provider: AiProvider, obj: JsonObject): AiModelReply {
    val err = obj["error"]
    if (err != null && err !is JsonNull) {
        throw AiException("${provider.name} 返回错误：${aiTruncate(aiErrorMessageFromElement(err) ?: err.toString(), 300)}")
    }
    val blocks = obj["content"] as? JsonArray
        ?: throw AiException("${provider.name} 返回了无法解析的响应（缺少 content）：${aiSingleLine(obj.toString(), 300)}")
    val text = StringBuilder()
    val calls = ArrayList<ToolCall>()
    var index = 0
    for (el in blocks) {
        val block = el as? JsonObject ?: continue
        when (block.aiString("type")) {
            "text" -> block.aiString("text")?.let { text.append(it) }
            "tool_use" -> {
                val name = block.aiString("name")?.trim().orEmpty()
                if (name.isEmpty()) continue
                val id = block.aiString("id")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "toolu_${index}_${System.nanoTime()}"
                val input = (block["input"] as? JsonObject)?.toString() ?: "{}"
                calls.add(ToolCall(id = id, name = name, arguments = input))
                index++
            }
            // "thinking" / "redacted_thinking" / future block types are ignored.
            else -> Unit
        }
    }
    return AiModelReply(text = text.toString().trim(), toolCalls = calls, rawContent = blocks.toString())
}

// ============================================================================ Gemini

private suspend fun callGemini(
    provider: AiProvider,
    temperature: Double,
    systemPrompt: String,
    history: List<ChatMessage>,
    tools: List<NovaTool>,
    reasoning: String,
    onText: (String) -> Unit,
    networkMode: String = "plain",
): AiModelReply {
    val body = buildJsonObject {
        put(
            "system_instruction",
            buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", systemPrompt) })
                })
            },
        )
        put("contents", buildGeminiContents(history))
        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(
                    buildJsonObject {
                        put("function_declarations", buildJsonArray {
                            for (tool in tools) {
                                add(
                                    buildJsonObject {
                                        put("name", tool.name)
                                        put("description", tool.description)
                                        val params = aiGeminiToolParameters(tool.parameters)
                                        if (params != null) put("parameters", params)
                                    },
                                )
                            }
                        })
                    },
                )
            })
        }
        put(
            "generationConfig",
            buildJsonObject {
                if (temperature.isFinite()) put("temperature", temperature.coerceIn(0.0, 2.0))
                if (reasoning != "auto") {
                    if (geminiUsesThinkingLevel(provider.model)) {
                        // Gemini 3.x / 4.x use thinkingLevel. Gemini 4 Carbon accepts LOW / MEDIUM / HIGH
                        // (thinkingBudget and MINIMAL are rejected with HTTP 400); "关闭" maps to the lowest level.
                        val level = when (reasoning) {
                            "off", "low" -> "LOW"
                            "medium" -> if (provider.model.lowercase().startsWith("gemini-4")) "MEDIUM" else "HIGH"
                            else -> "HIGH"
                        }
                        put("thinkingConfig", buildJsonObject { put("thinkingLevel", level) })
                    } else {
                        val thinkingBudget = when (reasoning) {
                            "off" -> 0
                            "low" -> 1024
                            "medium" -> 4096
                            else -> 8192
                        }
                        put("thinkingConfig", buildJsonObject { put("thinkingBudget", thinkingBudget) })
                    }
                }
            },
        )
    }
    val request = aiRequest(aiGeminiUrl(provider.baseUrl, provider.model))
        .header("x-goog-api-key", provider.apiKey.trim())
        .header("Accept", "application/json")
        .post(body.toString().toRequestBody(AiJsonMediaType))
        .build()
    return aiExecute(provider, request, networkMode) { resp ->
        handleJsonReply(provider, resp, onText) { obj -> parseGeminiJson(provider, obj) }
    }
}

/**
 * Converts history to Gemini `contents`: assistant tool calls become `functionCall`
 * parts, tool results become `functionResponse` parts in a user turn, and adjacent
 * turns with the same role are merged. Gemini thought signatures captured from
 * previous functionCall parts ride along inside [ToolCall.id] and are echoed back.
 */
private fun buildGeminiContents(history: List<ChatMessage>): JsonArray {
    val turns = ArrayList<Pair<String, MutableList<JsonObject>>>()
    fun addTurn(role: String, parts: List<JsonObject>) {
        if (parts.isEmpty()) return
        val last = turns.lastOrNull()
        if (last != null && last.first == role) {
            last.second.addAll(parts)
        } else {
            turns.add(role to parts.toMutableList())
        }
    }

    for (m in history) {
        when (m.role) {
            "user" -> addTurn(
                "user",
                listOf(buildJsonObject { put("text", m.content) }),
            )

            "assistant" -> {
                val parts = ArrayList<JsonObject>()
                if (m.content.isNotBlank()) {
                    parts.add(buildJsonObject { put("text", m.content) })
                }
                for (c in m.toolCalls) {
                    val signature = aiGeminiSignatureOf(c.id)
                    parts.add(
                        buildJsonObject {
                            put(
                                "functionCall",
                                buildJsonObject {
                                    put("name", c.name)
                                    put("args", aiParseArgumentsObject(c.arguments))
                                },
                            )
                            if (signature != null) put("thoughtSignature", signature)
                        },
                    )
                }
                addTurn("model", parts)
            }

            "tool" -> addTurn(
                "user",
                listOf(
                    buildJsonObject {
                        put(
                            "functionResponse",
                            buildJsonObject {
                                put("name", m.toolName?.takeIf { it.isNotBlank() } ?: "unknown_tool")
                                put(
                                    "response",
                                    buildJsonObject {
                                        put("result", m.content.ifBlank { "（工具没有返回内容）" })
                                    },
                                )
                            },
                        )
                    },
                ),
            )
        }
    }
    if (turns.isNotEmpty() && turns.first().first != "user") {
        turns.add(
            0,
            "user" to mutableListOf(buildJsonObject { put("text", "（继续之前的对话）") }),
        )
    }
    return buildJsonArray {
        for ((role, parts) in turns) {
            add(
                buildJsonObject {
                    put("role", role)
                    put("parts", buildJsonArray { parts.forEach { add(it) } })
                },
            )
        }
    }
}

private fun aiGeminiSignatureOf(toolCallId: String): String? {
    val idx = toolCallId.indexOf(AI_GEMINI_SIG_SEPARATOR)
    if (idx < 0) return null
    return toolCallId.substring(idx + AI_GEMINI_SIG_SEPARATOR.length).takeIf { it.isNotBlank() }
}

/** Gemini rejects OBJECT schemas without properties, so parameterless tools omit `parameters`. */
private fun aiGeminiToolParameters(schema: JsonObject): JsonObject? {
    val converted = aiGeminiSchema(schema)
    val props = converted["properties"] as? JsonObject
    if (props == null || props.isEmpty()) return null
    return converted
}

/**
 * Converts a JSON Schema object into the OpenAPI subset Gemini function declarations
 * accept: lowercase `type` names become uppercase enums, unsupported keywords are
 * dropped, and nested properties / items / anyOf are converted recursively.
 */
internal fun aiGeminiSchema(schema: JsonObject): JsonObject {
    val out = LinkedHashMap<String, JsonElement>()
    for ((key, value) in schema) {
        when (key) {
            "type" -> {
                val rawType = when (value) {
                    is JsonPrimitive -> value.contentOrNull
                    is JsonArray -> value
                        .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
                        .firstOrNull { it != "null" }
                    else -> null
                }
                val lower = rawType?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (lower.isNotEmpty() && lower != "null") {
                    out["type"] = JsonPrimitive(aiGeminiTypeName(lower) ?: lower.uppercase(Locale.ROOT))
                }
            }

            "properties" -> {
                val props = value as? JsonObject ?: continue
                out["properties"] = JsonObject(props.mapValues { (_, v) -> (v as? JsonObject)?.let { aiGeminiSchema(it) } ?: v })
            }

            "items" -> {
                val item = value as? JsonObject ?: continue
                out["items"] = aiGeminiSchema(item)
            }

            "anyOf", "oneOf", "allOf" -> {
                val list = value as? JsonArray ?: continue
                val converted = list.mapNotNull { (it as? JsonObject)?.let { s -> aiGeminiSchema(s) } }
                if (converted.isNotEmpty()) out["anyOf"] = JsonArray(converted)
            }

            in AI_GEMINI_UNSUPPORTED_SCHEMA_KEYS -> Unit

            else -> out[key] = value
        }
    }
    return JsonObject(out)
}

private fun aiGeminiTypeName(lowerType: String): String? = when (lowerType) {
    "object" -> "OBJECT"
    "string" -> "STRING"
    "integer" -> "INTEGER"
    "number" -> "NUMBER"
    "boolean" -> "BOOLEAN"
    "array" -> "ARRAY"
    else -> null
}

private fun parseGeminiJson(provider: AiProvider, obj: JsonObject): AiModelReply {
    val err = obj["error"]
    if (err != null && err !is JsonNull) {
        throw AiException("${provider.name} 返回错误：${aiTruncate(aiErrorMessageFromElement(err) ?: err.toString(), 300)}")
    }
    val candidates = obj["candidates"] as? JsonArray
    val candidate = candidates?.firstOrNull() as? JsonObject
    if (candidate == null) {
        val feedback = obj["promptFeedback"] as? JsonObject
        val blockReason = feedback?.aiString("blockReason")?.takeIf { it.isNotBlank() }
        val blockMessage = feedback?.aiString("blockReasonMessage")?.takeIf { it.isNotBlank() }
        val detail = when {
            blockReason != null && blockMessage != null -> "$blockReason（$blockMessage）"
            blockReason != null -> blockReason
            blockMessage != null -> blockMessage
            else -> null
        }
        val suffix = if (detail != null) "：提示词被拦截，原因 $detail" else "（可能是安全策略拦截或请求被拒绝）"
        throw AiException("${provider.name} 没有返回候选回复$suffix")
    }
    val parts = (candidate["content"] as? JsonObject)?.get("parts") as? JsonArray
    val text = StringBuilder()
    val calls = ArrayList<ToolCall>()
    var index = 0
    if (parts != null) {
        for (el in parts) {
            val part = el as? JsonObject ?: continue
            val isThought = part.aiBool("thought") ?: false
            val partText = part.aiString("text")
            if (!isThought && !partText.isNullOrEmpty()) text.append(partText)
            val fc = part["functionCall"] as? JsonObject ?: continue
            val name = fc.aiString("name")?.trim().orEmpty()
            if (name.isEmpty()) continue
            val args = fc["args"]?.let { aiArgsElementToObject(it) } ?: JsonObject(emptyMap())
            val signature = part.aiString("thoughtSignature")?.takeIf { it.isNotBlank() }
                ?: part.aiString("thought_signature")?.takeIf { it.isNotBlank() }
            var id = "gemini-$index-${System.nanoTime()}"
            if (signature != null) id = id + AI_GEMINI_SIG_SEPARATOR + signature
            calls.add(ToolCall(id = id, name = name, arguments = args.toString()))
            index++
        }
    }
    val replyText = text.toString().trim()
    if (replyText.isEmpty() && calls.isEmpty()) {
        val finish = candidate.aiString("finishReason")?.trim().orEmpty()
        if (finish in AI_GEMINI_BLOCK_FINISH_REASONS) {
            throw AiException("${provider.name} 未返回内容（finishReason: $finish），可能被安全策略拦截")
        }
    }
    return AiModelReply(text = replyText, toolCalls = calls)
}

private fun aiArgsElementToObject(el: JsonElement): JsonObject = when (el) {
    is JsonObject -> el
    is JsonPrimitive -> if (el.isString) aiParseArgumentsObject(el.content) else JsonObject(emptyMap())
    else -> JsonObject(emptyMap())
}
