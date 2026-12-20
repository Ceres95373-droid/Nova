package com.nova.toolbox.ai

import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.AiSettings
import com.nova.toolbox.data.ChatMessage
import com.nova.toolbox.data.NovaRepository
import com.nova.toolbox.data.NovaFeature
import com.nova.toolbox.data.activeProvider
import com.nova.toolbox.engine.ControlPlaneNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/**
 * Drives the Nova AI chat: appends the user message, runs the model/tool loop
 * against the active provider, persists assistant and tool messages, and publishes
 * live status ([busy], [streamingText], [statusText]) for the AI screen.
 *
 * Every request runs in [scope] on [Dispatchers.IO]; [stop] cancels the in-flight
 * OkHttp call immediately and invalidates any late state updates from the old job
 * via a generation counter.
 */
class NovaAiManager(private val repo: NovaRepository, private val tools: NovaToolExecutor) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    /** Live chain-of-thought text when a model reasons anyway (thinking mode / relay ignoring the toggle). */
    private val _reasoningText = MutableStateFlow("")
    val reasoningText: StateFlow<String> = _reasoningText.asStateFlow()

    /** Guards [currentJob], [generation] and the three state flows. */
    private val lock = Any()
    private var currentJob: Job? = null
    private var generation = 0L

    /**
     * Starts a conversation turn with [text]. No-op when a request is already in
     * flight or the text is blank. Returns immediately; the work happens on IO.
     */
    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        startTurn(appendUserText = trimmed)
    }

    /**
     * Removes only the latest turn's answer/tool messages and lets the model answer the same user message again.
     * The user message itself is kept (not duplicated), and the previous tool side effects are not rolled back.
     */
    fun regenerateLast() {
        startTurn(
            transform = { messages -> historyForRegenerate(messages) },
            appendUserText = null,
        )
    }

    /**
     * Replaces one of the user's earlier messages with [newText], drops the old replies after it, and immediately
     * asks the model for a new answer. No-op while a reply is streaming or if the message no longer exists.
     */
    fun editAndRegenerate(messageId: String, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        startTurn(
            transform = { messages -> editUserMessageForRegeneration(messages, messageId, trimmed) },
            appendUserText = null,
        )
    }

    /**
     * Starts one generation turn. [transform] (when present) prepares the persisted message history first
     * (edit / regenerate); [appendUserText] appends a new user message for a regular send.
     */
    private fun startTurn(
        transform: ((List<ChatMessage>) -> List<ChatMessage>?)? = null,
        appendUserText: String?,
    ) {
        synchronized(lock) {
            if (_busy.value) return
            val replacement = if (transform != null) {
                transform(repo.chat.value) ?: return
            } else {
                null
            }
            _busy.value = true
            _streamingText.value = ""
            _reasoningText.value = ""
            _statusText.value = "正在思考…"
            val gen = ++generation
            repo.beginAiTurn()
            if (transform != null && replacement != null) {
                repo.updateChat { replacement }
            }
            currentJob = scope.launch { runConversation(appendUserText, gen) }
        }
    }

    /**
     * Cancels the in-flight request and resets busy/streaming state immediately.
     * Any partial streamed text is kept in the chat with a short "stopped" note.
     */
    fun stop() {
        val jobToCancel: Job?
        val partial: String
        synchronized(lock) {
            if (!_busy.value) return
            generation++
            jobToCancel = currentJob
            currentJob = null
            partial = _streamingText.value.trim()
            _busy.value = false
            _streamingText.value = ""
            _reasoningText.value = ""
            _statusText.value = "已停止"
        }
        jobToCancel?.cancel()
        runCatching {
            val note = if (partial.isBlank()) NOTE_STOPPED else "$partial\n\n$NOTE_STOPPED"
            repo.appendChat(ChatMessage(role = "assistant", content = note))
        }
    }

    /** Stops any in-flight request, then wipes the persistent chat history. */
    fun clearChat() {
        stop()
        repo.clearChat()
    }

    /** Starts a new conversation, keeping the previous one in the history list. */
    fun newChat() {
        stop()
        repo.newSession()
    }

    /** Switches to a stored conversation; any in-flight generation is stopped first. */
    fun switchSession(id: String) {
        if (id == repo.activeSessionId.value) return
        stop()
        repo.switchSession(id)
    }

    fun deleteSession(id: String) {
        if (id == repo.activeSessionId.value) stop()
        repo.deleteSession(id)
    }

    /** Runs a user-facing self-made feature (from 「我的创造」) without going through the model. */
    fun runFeature(featureId: String) {
        val feature = repo.data.value.features.firstOrNull { it.id == featureId } ?: return
        synchronized(lock) {
            if (_busy.value) return
            _busy.value = true
            _streamingText.value = ""
            _reasoningText.value = ""
            _statusText.value = "正在运行「${feature.name}」…"
            val gen = ++generation
            repo.beginAiTurn()
            currentJob = scope.launch { runFeatureConversation(feature, gen) }
        }
    }

    private suspend fun runFeatureConversation(feature: NovaFeature, gen: Long) {
        try {
            val result = tools.runFeatureSteps(feature) { index, tool ->
                setStatus(gen, "正在运行「${feature.name}」：第 ${index + 1}/${feature.steps.size} 步 ${tool}…")
            }
            if (!isCurrent(gen)) return
            val failed = result.trimStart().startsWith("错误")
            repo.appendChat(
                ChatMessage(
                    role = "assistant",
                    content = if (failed) "自造功能运行失败：\n$result" else "⚡ $result",
                    error = failed,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (isCurrent(gen)) {
                runCatching {
                    repo.appendChat(
                        ChatMessage(
                            role = "assistant",
                            content = "自造功能运行失败：${t.message ?: t.javaClass.simpleName}",
                            error = true,
                        ),
                    )
                }
            }
        } finally {
            synchronized(lock) {
                if (gen == generation) {
                    _busy.value = false
                    _streamingText.value = ""
                    _reasoningText.value = ""
                    _statusText.value = ""
                    currentJob = null
                }
            }
        }
    }

    /**
     * Tests a provider configuration (including unsaved drafts from the provider
     * dialog) with a tiny non-streaming request. Does not touch chat or busy state.
     * Throws an [Exception] with a readable Chinese message on failure.
     */
    suspend fun testProvider(provider: AiProvider): String = withContext(Dispatchers.IO) {
        aiTestProvider(provider)
    }

    // ------------------------------------------------------------------ internals

    private fun isCurrent(gen: Long): Boolean = synchronized(lock) { gen == generation }

    private fun setStreaming(gen: Long, text: String) {
        synchronized(lock) { if (gen == generation) _streamingText.value = text }
    }

    private fun setStatus(gen: Long, text: String) {
        synchronized(lock) { if (gen == generation) _statusText.value = text }
    }

    private fun setReasoning(gen: Long, text: String) {
        synchronized(lock) { if (gen == generation) _reasoningText.value = text }
    }

    /** Called from the network thread whenever streamed assistant text grows. */
    private fun onModelText(gen: Long, partial: String) {
        synchronized(lock) {
            if (gen != generation) return
            _streamingText.value = partial
            if (partial.isNotEmpty()) _statusText.value = STATUS_STREAMING
        }
    }

    /** Called from the network thread whenever streamed chain-of-thought text grows. */
    private fun onModelReasoning(gen: Long, partial: String) {
        synchronized(lock) {
            if (gen != generation) return
            _reasoningText.value = partial
            if (partial.isNotEmpty()) _statusText.value = "模型正在思考（实时显示思考内容）…"
        }
    }

    /**
     * Calls the active model over up to two network paths and watches the first response.
     * - plain: ordinary OkHttp sockets (follows active VPN / system network);
     * - protected: sockets protected from Nova's VPN and bound to the underlying network.
     * A path that stays silent past its first-activity limit is cancelled and the other path
     * is tried. Once any text/thinking delta arrives, the active path is allowed to finish
     * (non-thinking total cap 50s, explicit thinking cap 240s), so long answers are not cut.
     */
    private suspend fun callModelWithFallback(
        gen: Long,
        settings: AiSettings,
        provider: AiProvider,
        systemPrompt: String,
        toolList: List<NovaTool>,
        thinkingRequested: Boolean,
    ): AiModelReply {
        val paths = if (ControlPlaneNetwork.isVpnServiceAlive) listOf("plain", "protected") else listOf("plain")
        val firstLimits = when {
            thinkingRequested -> longArrayOf(45_000L, 120_000L)
            paths.size > 1 -> longArrayOf(8_000L, 30_000L)
            else -> longArrayOf(18_000L)
        }
        val overallLimit = if (thinkingRequested) 240_000L else 60_000L
        var lastError: Throwable? = null
        for ((index, path) in paths.withIndex()) {
            currentCoroutineContext().ensureActive()
            synchronized(lock) { if (gen != generation) throw CancellationException("superseded") }
            setStreaming(gen, "")
            setReasoning(gen, "")
            setStatus(gen, if (index == 0) STATUS_THINKING else "系统网络通道无响应，正在切换直连通道重试…")
            val firstLimit = firstLimits.getOrElse(index) { firstLimits.last() }
            val startedAt = System.currentTimeMillis()
            var timedOut: String? = null
            var failure: Throwable? = null
            var reply: AiModelReply? = null
            coroutineScope {
                val job = async(Dispatchers.IO) {
                    aiCallModel(
                        provider = provider,
                        settings = settings,
                        systemPrompt = systemPrompt,
                        history = repo.chat.value,
                        tools = toolList,
                        onText = { partial -> onModelText(gen, partial) },
                        onReasoning = { partial -> onModelReasoning(gen, partial) },
                        networkMode = path,
                    )
                }
                try {
                    var activitySeen = false
                    while (job.isActive) {
                        val now = System.currentTimeMillis()
                        val activeNow = _streamingText.value.isNotBlank() || _reasoningText.value.isNotBlank()
                        if (activeNow) {
                            activitySeen = true
                            if (now - startedAt > overallLimit) {
                                timedOut = "overall"
                                job.cancel()
                                break
                            }
                        } else if (!activitySeen && now - startedAt > firstLimit) {
                            timedOut = "first"
                            job.cancel()
                            break
                        }
                        delay(50L)
                    }
                    if (timedOut == null) {
                        try {
                            reply = job.await()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            failure = t
                        }
                    } else {
                        job.cancelAndJoin()
                    }
                } finally {
                    if (job.isActive) job.cancel()
                }
            }
            val done = reply
            if (done != null) return done
            if (timedOut != null) {
                val seconds = (if (timedOut == "first") firstLimit else overallLimit) / 1000
                val pathLabel = if (path == "plain") "系统网络/VPN 通道" else "直连通道"
                val switching = index < paths.lastIndex
                lastError = AiException(
                    if (timedOut == "overall") {
                        "模型持续输出思考超过 $seconds 秒仍未完成正文或工具调用，已自动停止。可以把思考强度调低，或换一个更快的模型。"
                    } else if (switching) {
                        "$pathLabel ${seconds} 秒内没有任何返回，正在切换备用通道…"
                    } else {
                        "$pathLabel ${seconds} 秒内没有任何返回，已自动停止。请检查当前网络/节点、服务商接口地址与模型名称；若模型是 deepseek-reasoner 等纯推理模型，换用 deepseek-flash，或在服务商设置里确认 API Key 与余额。"
                    },
                )
                setStreaming(gen, "")
                setReasoning(gen, "")
                continue
            }
            val err = failure ?: continue
            lastError = err
            val hasPartial = _streamingText.value.isNotBlank() || _reasoningText.value.isNotBlank()
            if (err !is AiException) throw err
            if (!isTransientNetworkError(err) || hasPartial || index == paths.lastIndex) throw err
            setStreaming(gen, "")
            setReasoning(gen, "")
            setStatus(gen, "网络正在重连（切换备用通道）…")
            delay(300L)
        }
        val last = lastError
        if (last is AiException) throw AiException("模型请求失败（已尝试所有可用网络通道）：${last.message}")
        throw last ?: AiException("模型请求失败")
    }

    private suspend fun runConversation(userText: String?, gen: Long) {
        try {
            if (!isCurrent(gen)) return
            if (userText != null) {
                repo.appendChat(ChatMessage(role = "user", content = userText))
            }
            runToolLoop(gen)
        } catch (e: CancellationException) {
            // User pressed stop (or the scope was cancelled): no error bubble, just clean up.
            throw e
        } catch (t: Throwable) {
            if (isCurrent(gen)) {
                val provider = repo.data.value.ai.activeProvider()
                val message = readableError(provider, t)
                runCatching {
                    repo.appendChat(ChatMessage(role = "assistant", content = message, error = true))
                }
            }
        } finally {
            synchronized(lock) {
                if (gen == generation) {
                    _busy.value = false
                    _streamingText.value = ""
                    _statusText.value = ""
                    currentJob = null
                }
            }
        }
    }

    private suspend fun runToolLoop(gen: Long) {
        val modeData = repo.data.value
        val creativeMode = modeData.ai.chatMode == "creative"
        val toolList = tools.toolsForMode(if (creativeMode) "creative" else "standard")
        // Models occasionally get stuck repeating the exact same tool call. Answer such a repeat
        // with a correction instead of executing it again and spinning the loop.
        val executedSignatures = HashSet<String>()
        for (iteration in 0 until MAX_MODEL_CALLS) {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(gen)) return
            val data = repo.data.value
            val provider = data.ai.activeProvider()
                ?: throw AiException("还没有配置 AI 服务商，请先在「AI 服务商」设置中添加一个服务商并填写 API Key")
            aiRequireProviderReady(provider)

            setStreaming(gen, "")
            setStatus(gen, if (iteration == 0) STATUS_THINKING else STATUS_WAITING)
            setReasoning(gen, "")
            val systemPrompt = aiBuildSystemPrompt(data.ai.systemPrompt, tools.currentStateSummary()) +
                if (creativeMode) CREATIVE_MODE_PROMPT else ""
            val reasoningLevel = data.ai.reasoningLevel.lowercase(Locale.ROOT)
            val thinkingRequested = reasoningLevel in setOf("low", "medium", "high")
            // Dual-path call: normal system networking (what every other app uses, through the
            // active VPN if one is connected) first; if it produces no byte within a short
            // first-response window, retry through the VPN-bypassing control-plane path.
            // This covers both a slow/blocked proxy node and OEMs where binding a protected
            // socket to the underlying network black-holes traffic.
            val reply = callModelWithFallback(gen, data.ai, provider, systemPrompt, toolList, thinkingRequested)
            currentCoroutineContext().ensureActive()
            if (!isCurrent(gen)) return
            setReasoning(gen, "")

            if (reply.toolCalls.isNotEmpty()) {
                // Persist the assistant tool-call message BEFORE executing any tool.
                repo.appendChat(
                    ChatMessage(
                        role = "assistant",
                        content = reply.text,
                        toolCalls = reply.toolCalls,
                        rawContent = reply.rawContent,
                        reasoningContent = reply.reasoningContent,
                    ),
                )
                setStreaming(gen, "")
                for (call in reply.toolCalls) {
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent(gen)) return
                    setStatus(gen, "正在调用工具 ${call.name}…")
                    val signature = call.name + "\u0000" + call.arguments.trim()
                    val result = if (!executedSignatures.add(signature)) {
                        "错误：本轮已经用相同参数调用过 ${call.name}，请勿重复调用同一工具。请基于已有结果继续，或直接回答用户。"
                    } else {
                        try {
                            tools.execute(call.name, call.arguments)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            "错误：工具 ${call.name} 执行失败：${aiTruncate(t.message ?: t.javaClass.simpleName, 200)}"
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent(gen)) return
                    val isError = toolResultIsError(result)
                    repo.appendChat(
                        ChatMessage(
                            role = "tool",
                            content = result,
                            toolCallId = call.id,
                            toolName = call.name,
                            error = isError,
                        ),
                    )
                    // start_vpn / reload_engine / DNS changes can invalidate sockets that were
                    // opened before the tunnel existed. Always fetch with a fresh control-plane
                    // connection for the next model round instead of reusing a stale one.
                    AiHttp.evictAll()
                    setStatus(gen, STATUS_THINKING)
                }
                continue
            }

            val finalText = reply.text.trim()
            if (finalText.isEmpty()) {
                setStreaming(gen, "")
                repo.appendChat(
                    ChatMessage(
                        role = "assistant",
                        content = if (reply.reasoningContent.isNotBlank()) {
                            "模型只返回了思考内容，没有给出正文或工具调用（当前服务商可能仍强制开启思考）。请再试一次、换一个模型，或检查接口是否支持关闭思考。"
                        } else {
                            "模型没有返回任何内容。请稍后重试，或检查 AI 服务商的模型名称与接口配置。"
                        },
                        error = true,
                    ),
                )
            } else {
                // Non-streaming providers report their text via onText right before returning;
                // make sure the streaming bubble shows the complete text before it is committed.
                setStreaming(gen, finalText)
                    repo.appendChat(ChatMessage(role = "assistant", content = finalText, reasoningContent = reply.reasoningContent))
                setStreaming(gen, "")
            }
            setStatus(gen, "")
            return
        }
        if (isCurrent(gen)) {
            setStreaming(gen, "")
            repo.appendChat(
                ChatMessage(
                    role = "assistant",
                    content = "工具调用次数超过上限，已停止。",
                    error = true,
                ),
            )
        }
    }

    private fun toolResultIsError(result: String): Boolean {
        val t = result.trimStart()
        return t.startsWith("错误") || t.startsWith("error:", ignoreCase = true)
    }

    /**
     * aiCallModel wraps OkHttp I/O failures in AiException with a human-readable
     * Chinese prefix, so HTTP errors and network drops cannot be told apart by
     * type alone. Treat only the transport failures below as retryable.
     */
    private fun isTransientNetworkError(t: Throwable): Boolean {
        if (t is IOException) return true
        if (t !is AiException) return false
        val message = t.message ?: return false
        return TRANSIENT_ERROR_MARKERS.any { message.contains(it, ignoreCase = true) }
    }

    private fun readableError(provider: AiProvider?, t: Throwable): String {
        if (t is AiException) {
            return t.message?.trim()?.takeIf { it.isNotEmpty() } ?: "AI 请求失败，请稍后重试"
        }
        val name = provider?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "AI 服务商"
        val detail = aiSingleLine(t.message ?: "", 300)
        return if (detail.isEmpty()) {
            "调用 $name 时发生错误（${t.javaClass.simpleName}），请稍后重试"
        } else {
            "调用 $name 时发生错误：$detail"
        }
    }

    companion object {
        /** Maximum number of model calls (including tool-call rounds) for one user message. */
        private const val MAX_MODEL_CALLS = 6
        private const val CREATIVE_MODE_PROMPT = """

【当前为创造模式】
你除了正常使用原有工具外，还可以通过 create_feature / update_feature / delete_feature / list_features / run_feature 给自己和 Nova 创造新的持久化功能。每个自造功能是一组按顺序执行的已有普通工具步骤（带预设参数），创建后会显示在 AI 页的「我的创造」区域，用户点击卡片即可运行，也可以让你用 run_feature 运行。
- 当用户想要一个新的快捷操作、组合功能、自动化流程、按钮或小工具（例如「一键切夜间模式」「启动 VPN 后顺便测速」「一键恢复我喜欢的排版配色」）时，先 list_features 查重，再调用 create_feature 设计好 name、description、icon（一个 emoji）和 steps。
- steps 里每步是 {"tool":"已有普通工具名","arguments":{...}}；arguments 的格式和字段必须和直接调用该普通工具完全一致（参考工具定义）。只能组合已有普通工具，不能用 create_feature/update_feature/delete_feature/list_features/run_feature 作为步骤，不能写任意代码，也不能修改 APK。需要用户手动授权或系统弹窗的动作（如选相册图片）无法自动完成，请改用不依赖这些的动作。
- 先想清楚流程再创建；尽量少而精（1-6 步）。创建后用中文告诉用户：功能叫什么、能做什么、已在「我的创造」里可以点按运行；若用户要求修改，用 update_feature；要求删除，用 delete_feature。
- 创造模式也可以照常处理普通请求（改外观、路由、DNS、节点、设置等），不要在只是普通请求时强行创建无意义的功能。

【用代码造插件 · create_plugin】当用户想要“真正的插件/带界面的新功能/有代码逻辑的功能/像 Harness 一样写个插件并重启后还在”，使用 create_plugin 而不是只用 create_feature：
- 你写一个 HTML 片段（不要写 <html>/<head>/<body>，可包含 <style> 和 <script>），保存为持久化插件并显示在「我的插件」；用户点卡片后 Nova 在沙箱 WebView 中运行你的代码，重启 App 后源码和启用状态仍在。用户点卡片不需要再调用模型。
- 宿主提供 CSS 变量：--bg（背景）、--surface（卡片）、--text（正文）、--muted（次要文字）、--accent（强调色）、--border（边框）；请基于这些变量写风格统一的界面，可自行写内联 <style>，不要引用外部 CSS/JS/图片/CDN，插件不能直接联网。
- JavaScript 只能通过宿主 SDK 与 Nova 交互：`await Nova.call("工具名", {参数对象})` 返回该普通工具的执行结果字符串（成功/错误信息，与工具直接返回一致；仅允许已有 35 个普通工具，不能调用创造/插件类工具）；`Nova.toast("文字")` 弹提示；`Nova.close()` 关闭插件。示例：
  `<button onclick="load()">查看节点</button><pre id="out">…</pre><script>async function load(){ const r = await Nova.call("list_profiles", {}); document.getElementById("out").textContent = r; } load().catch(e=>{ document.getElementById("out").textContent = "出错：" + e.message; });</script>`
- 必须写健壮：DOM 元素存在后再绑定事件；所有异步操作 await + try/catch 并把错误显示在界面上；不要使用未定义的库、外部资源、top-level await 或可选链之外的新语法兼容风险。脚本抛错、未处理 Promise 拒绝或 WebView 渲染崩溃会触发安全熔断：Nova 自动停用插件、保存 lastError，并把 WebView 换成错误面板，下次打开直接跳过它，不会让 App 崩溃。要避免这种停用，就用 try/catch 捕获可预见的失败（例如工具返回以“错误”开头时把它显示出来，而不是抛出异常）。
- 插件能做的事举例：读取 get_state/list_profiles/get_routing/get_dns 并画仪表盘或自定义卡片界面；按钮触发 select_profile、start_vpn/stop_vpn、test_connection、set_theme_mode、set_color_palette、add_route_rule 等；自己用 JS 做计算、筛选、排序、生成配置清单、批量流程。它不能访问 Android 文件系统、通讯录、任意原生 API 或绕过权限。
- 用户说插件出错/打不开：先 list_plugins 读取 lastError 与原 code，分析后 update_plugin 提交修复源码（版本 +1、清除错误并重新启用）；再请用户打开验证。创建/修改后用中文说明：插件名称、能做什么、在「我的插件」点开即可运行、出错会自动停用避免崩溃。
"""
        private const val NOTE_STOPPED = "（已停止生成）"
        private const val STATUS_THINKING = "正在思考…"
        private const val STATUS_WAITING = "等待模型响应…"
        private const val STATUS_STREAMING = "正在生成回复…"
        private val TRANSIENT_ERROR_MARKERS = listOf(
            "网络请求失败",
            "无法建立连接",
            "请求超时",
            "无法解析接口域名",
            "TLS/SSL 握手失败",
            "unexpected end of stream",
            "connection reset",
            "connection abort",
        )
    }
}
