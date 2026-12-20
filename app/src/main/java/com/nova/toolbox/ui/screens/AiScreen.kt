package com.nova.toolbox.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.ai.regeneratableAssistantId
import com.nova.toolbox.data.ChatMessage
import com.nova.toolbox.data.ChatSession
import com.nova.toolbox.data.ToolCall
import com.nova.toolbox.data.activeProvider
import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.NovaFeature
import com.nova.toolbox.data.NovaPlugin
import com.nova.toolbox.data.AiSettings
import com.nova.toolbox.data.REASONING_LEVELS
import com.nova.toolbox.data.modelListFor
import com.nova.toolbox.data.reasoningLevelLabel
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.components.AiAvatar
import com.nova.toolbox.ui.components.copyAiAvatarToFiles
import com.nova.toolbox.ui.components.PastelIcon
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.ProviderLogo
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Danger
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.Latte
import com.nova.toolbox.ui.theme.Lilac
import com.nova.toolbox.ui.theme.LilacDeep
import com.nova.toolbox.ui.theme.Mist
import com.nova.toolbox.ui.theme.MistDeep
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.PeachSoft
import com.nova.toolbox.ui.theme.Rose
import com.nova.toolbox.ui.theme.RoseDeep
import com.nova.toolbox.ui.theme.Sage
import com.nova.toolbox.ui.theme.SageDeep
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------- AI chat screen

private data class AiSuggestion(
    val text: String,
    val icon: ImageVector,
    val tint: Color,
    val background: Color,
)

@Composable
private fun aiSuggestions(): List<AiSuggestion> = listOf(
    AiSuggestion("检查当前配置并告诉我哪里可以优化", Icons.Rounded.Tune, CaramelDeep, Butter),
    AiSuggestion("让国内网站直连，其它流量走代理", Icons.Rounded.Public, SageDeep, Sage),
    AiSuggestion("把 DNS 改成 DoH 并刷新连接", Icons.Rounded.Dns, MistDeep, Mist),
    AiSuggestion("诊断一下为什么无法连接", Icons.Rounded.Bolt, LilacDeep, Lilac),
)

private val whitespaceRegex = Regex("\\s+")

@Composable
fun AiScreen() {
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val messages by NovaGraph.repo.chat.collectAsStateWithLifecycle()
    val sessions by NovaGraph.repo.sessions.collectAsStateWithLifecycle()
    val activeSessionId by NovaGraph.repo.activeSessionId.collectAsStateWithLifecycle()
    val busy by NovaGraph.ai.busy.collectAsStateWithLifecycle()
    val streaming by NovaGraph.ai.streamingText.collectAsStateWithLifecycle()
    val status by NovaGraph.ai.statusText.collectAsStateWithLifecycle()
    val reasoning by NovaGraph.ai.reasoningText.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val listState = rememberLazyListState()

    var input by rememberSaveable { mutableStateOf("") }
    var showProviders by rememberSaveable { mutableStateOf(false) }
    var showSessions by rememberSaveable { mutableStateOf(false) }
    var showModels by rememberSaveable { mutableStateOf(false) }
    var showThinking by rememberSaveable { mutableStateOf(false) }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var runningPluginId by remember { mutableStateOf<String?>(null) }
    var disabledPlugin by remember { mutableStateOf<NovaPlugin?>(null) }
    var toolCallDetail by remember { mutableStateOf<ToolCall?>(null) }
    var toolResultDetail by remember { mutableStateOf<ChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    val scope = rememberCoroutineScope()
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val saved = copyAiAvatarToFiles(context, uri)
                if (saved != null) {
                    NovaGraph.repo.updateAi { it.copy(avatar = "file:$saved") }
                    Toast.makeText(context, "AI 管家头像已更新", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "无法读取这张图片", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val openAvatarPicker: () -> Unit = {
        showAvatarDialog = false
        runCatching { avatarPicker.launch("image/*") }
            .onFailure { Toast.makeText(context, "无法打开相册", Toast.LENGTH_SHORT).show() }
    }

    val provider = data.ai.activeProvider()
    val providerReady = provider != null && provider.apiKey.isNotBlank() && provider.model.isNotBlank()
    val bannerText: String? = when {
        provider == null -> "还没有配置 AI 服务商"
        provider.apiKey.isBlank() -> "还没有配置 ${provider.name} 的 API Key"
        provider.model.isBlank() -> "还没有为 ${provider.name} 配置模型"
        else -> null
    }
    val hasChat = messages.isNotEmpty() || busy

    val submit: (String) -> Unit = { raw ->
        val text = raw.trim()
        if (text.isNotEmpty() && !busy) {
            NovaGraph.ai.send(text)
        }
    }
    val copyToClipboard: (String) -> Unit = { text ->
        if (text.isNotBlank()) {
            runCatching {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Nova AI", text))
                Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "复制失败", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val lastAnswerId = remember(messages) { regeneratableAssistantId(messages) }

    // Keep the newest message / streaming text in view. Item layout mirrors the
    // list below: every message, plus one trailing streaming bubble while busy.
    LaunchedEffect(messages.size, busy, streaming.length, activeSessionId) {
        val lastIndex = if (busy) messages.size else messages.size - 1
        if (lastIndex >= 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
            AiHeader(
                brandName = data.appearance.brandName,
                avatarRef = data.ai.avatar,
                chatMode = data.ai.chatMode,
                onChatModeChange = { newMode ->
                    if (newMode != data.ai.chatMode) {
                        if (busy) {
                            Toast.makeText(context, "请先停止或等待当前回复完成，再切换模式", Toast.LENGTH_SHORT).show()
                        } else {
                            NovaGraph.repo.updateAi { it.copy(chatMode = newMode) }
                            Toast.makeText(
                                context,
                                if (newMode == "creative") "已切到创造模式：可以让 AI 给你造新功能了" else "已切到标准模式",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                providerId = provider?.id,
                providerName = provider?.name,
                providerReady = providerReady,
                modelName = provider?.model.orEmpty(),
                reasoningLevel = data.ai.reasoningLevel,
                onOpenProviders = { showProviders = true },
                onOpenModels = { showModels = true },
                onOpenThinking = { showThinking = true },
                onOpenSessions = { showSessions = true },
                onOpenAvatar = { showAvatarDialog = true },
                onNewChat = {
                    NovaGraph.ai.newChat()
                    input = ""
                    toolCallDetail = null
                    toolResultDetail = null
                    Toast.makeText(context, "已开启新对话", Toast.LENGTH_SHORT).show()
                },
            )

        if (bannerText != null) {
            ProviderConfigBanner(
                text = bannerText,
                onConfigure = { showProviders = true },
            )
        }

        if (data.ai.chatMode == "creative") {
            CreativeWorkbench(
                features = data.features,
                plugins = data.plugins,
                tipsDismissed = data.ai.creativeTipsDismissed,
                onDismissTips = { NovaGraph.repo.updateAi { it.copy(creativeTipsDismissed = true) } },
                onShowTips = { NovaGraph.repo.updateAi { it.copy(creativeTipsDismissed = false) } },
                busy = busy,
                onRun = { feature -> NovaGraph.ai.runFeature(feature.id) },
                onDelete = { feature ->
                    NovaGraph.repo.deleteFeature(feature.id)
                    Toast.makeText(context, "已删除自造功能「${feature.name}」", Toast.LENGTH_SHORT).show()
                },
                onOpenPlugin = { plugin ->
                    if (plugin.enabled) {
                        NovaGraph.repo.markPluginRun(plugin.id)
                        runningPluginId = plugin.id
                    } else {
                        disabledPlugin = plugin
                    }
                },
                onDeletePlugin = { plugin ->
                    NovaGraph.repo.deletePlugin(plugin.id)
                    Toast.makeText(context, "已删除自造插件「${plugin.name}」", Toast.LENGTH_SHORT).show()
                },
            )
        }

        if (!hasChat) {
            WelcomeHero(
                avatarRef = data.ai.avatar,
                onOpenAvatar = { showAvatarDialog = true },
                busy = busy,
                onSuggestion = { suggestion -> submit(suggestion) },
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    ChatMessageItem(
                        message = message,
                        avatarRef = data.ai.avatar,
                        actionsEnabled = !busy,
                        canRegenerate = message.id == lastAnswerId,
                        onCopy = { copyToClipboard(message.content) },
                        onEdit = { editingMessage = message },
                        onRegenerate = {
                            toolCallDetail = null
                            toolResultDetail = null
                            NovaGraph.ai.regenerateLast()
                        },
                        onToolCallClick = { call -> toolCallDetail = call },
                        onToolResultClick = { result -> toolResultDetail = result },
                    )
                }
                if (busy) {
                    item {
                        StreamingBubble(
                            avatarRef = data.ai.avatar,
                            text = streaming,
                            status = status.ifBlank { "正在思考…" },
                            reasoning = reasoning,
                        )
                    }
                }
            }
        }

        ChatInputBar(
            value = input,
            onValueChange = { input = it },
            busy = busy,
            onSend = {
                val text = input.trim()
                if (text.isNotEmpty() && !busy) {
                    NovaGraph.ai.send(text)
                    input = ""
                }
            },
            onStop = { NovaGraph.ai.stop() },
        )
    }

    if (showProviders) {
        ProviderDialog(onDismiss = { showProviders = false })
    }

    if (showSessions) {
        SessionsDialog(
            sessions = sessions,
            activeId = activeSessionId,
            onDismiss = { showSessions = false },
            onNew = {
                NovaGraph.ai.newChat()
                input = ""
                toolCallDetail = null
                toolResultDetail = null
                showSessions = false
            },
            onSwitch = { id ->
                NovaGraph.ai.switchSession(id)
                input = ""
                toolCallDetail = null
                toolResultDetail = null
                showSessions = false
            },
            onDelete = { id ->
                NovaGraph.ai.deleteSession(id)
                input = ""
                toolCallDetail = null
                toolResultDetail = null
                Toast.makeText(context, "对话已删除", Toast.LENGTH_SHORT).show()
            },
        )
    }

    editingMessage?.let { editing ->
        EditMessageDialog(
            original = editing.content,
            onDismiss = { editingMessage = null },
            onConfirm = { newText ->
                editingMessage = null
                input = ""
                toolCallDetail = null
                toolResultDetail = null
                NovaGraph.ai.editAndRegenerate(editing.id, newText)
            },
        )
    }

    if (showModels) {
        ModelPickerDialog(
            ai = data.ai,
            activeProvider = provider,
            onDismiss = { showModels = false },
            onPick = { pickedProvider, model ->
                NovaGraph.repo.updateAi { ai ->
                    ai.copy(
                        activeId = pickedProvider.id,
                        providers = ai.providers.map { p ->
                            if (p.id == pickedProvider.id) p.copy(model = model) else p
                        },
                    )
                }
                if (pickedProvider.apiKey.isBlank()) {
                    Toast.makeText(context, "已选择 ${pickedProvider.name} · $model；请先在服务商里填写 API Key", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "已切换模型：$model", Toast.LENGTH_SHORT).show()
                }
                showModels = false
            },
        )
    }

    if (showThinking) {
        ThinkingLevelDialog(
            current = data.ai.reasoningLevel,
            onDismiss = { showThinking = false },
            onPick = { level ->
                NovaGraph.repo.updateAi { it.copy(reasoningLevel = level) }
                showThinking = false
            },
        )
    }

    if (showAvatarDialog) {
        AiAvatarDialog(
            avatarRef = data.ai.avatar,
            hasCustom = data.ai.avatar.startsWith("file:"),
            onDismiss = { showAvatarDialog = false },
            onPickGallery = openAvatarPicker,
            onReset = {
                NovaGraph.repo.updateAi { it.copy(avatar = "") }
                showAvatarDialog = false
                Toast.makeText(context, "已恢复默认 AI 头像", Toast.LENGTH_SHORT).show()
            },
        )
    }

    val activePlugin = runningPluginId?.let { id -> data.plugins.firstOrNull { it.id == id } }
    if (activePlugin != null) {
        PluginHostDialog(plugin = activePlugin, onDismiss = { runningPluginId = null })
    }
    val brokenPlugin = disabledPlugin?.let { stale -> data.plugins.firstOrNull { it.id == stale.id } }
    if (brokenPlugin != null && runningPluginId == null) {
        PluginDisabledDialog(
            plugin = brokenPlugin,
            onDismiss = { disabledPlugin = null },
            onReenableAndOpen = {
                NovaGraph.repo.setPluginEnabled(brokenPlugin.id, true)
                disabledPlugin = null
                NovaGraph.repo.markPluginRun(brokenPlugin.id)
                runningPluginId = brokenPlugin.id
            },
        )
    }

    toolCallDetail?.let { call ->
        ToolDetailDialog(
            title = "工具调用",
            toolName = call.name,
            body = prettyJson(call.arguments),
            error = false,
            onDismiss = { toolCallDetail = null },
        )
    }
    toolResultDetail?.let { result ->
        ToolDetailDialog(
            title = "工具结果",
            toolName = result.toolName ?: "未知工具",
            body = result.content.ifBlank { "（工具没有返回内容）" },
            error = result.error,
            onDismiss = { toolResultDetail = null },
        )
    }
}

// ---------------------------------------------------------------------------- header

@Composable
private fun AiHeader(
    brandName: String,
    avatarRef: String,
    chatMode: String,
    onChatModeChange: (String) -> Unit,
    providerId: String?,
    providerName: String?,
    providerReady: Boolean,
    modelName: String,
    reasoningLevel: String,
    onOpenProviders: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenThinking: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenAvatar: () -> Unit,
    onNewChat: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenAvatar),
                contentAlignment = Alignment.Center,
            ) {
                AiAvatar(avatarRef = avatarRef, size = 46.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${brandName.trim().ifBlank { "Nova" }} AI",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "说句话，帮你调好网络",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Mocha,
                )
            }
            HeaderCircleButton(icon = Icons.Rounded.History, description = "历史对话", onClick = onOpenSessions)
            Spacer(Modifier.width(4.dp))
            HeaderCircleButton(icon = Icons.Rounded.AddComment, description = "开启新对话", onClick = onNewChat)
        }
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Provider pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CreamSurface)
                    .border(1.dp, OutlineSoft, RoundedCornerShape(50))
                    .clickable(onClick = onOpenProviders)
                    .padding(start = 5.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProviderLogo(providerId = providerId.orEmpty(), size = 22.dp, logoFraction = 0.72f)
                Spacer(Modifier.width(5.dp))
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (providerReady) SageDeep else Caramel))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = providerName ?: "选择服务商",
                    style = MaterialTheme.typography.labelMedium,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 74.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "切换 AI 服务商",
                    tint = Mocha,
                    modifier = Modifier.size(16.dp),
                )
            }
            // Model pill (takes remaining width)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(CreamSurface)
                    .border(1.dp, OutlineSoft, RoundedCornerShape(50))
                    .clickable(onClick = onOpenModels)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = modelName.ifBlank { "选择模型" },
                    style = MaterialTheme.typography.labelMedium,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "选择模型",
                    tint = Mocha,
                    modifier = Modifier.size(16.dp),
                )
            }
            // Thinking level pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CreamSurface)
                    .border(1.dp, OutlineSoft, RoundedCornerShape(50))
                    .clickable(onClick = onOpenThinking)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "思考·${reasoningLevelLabel(reasoningLevel)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Espresso,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(50))
                .background(CreamMuted)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AiModeChip(
                text = "标准模式",
                icon = Icons.Rounded.Tune,
                value = "standard",
                current = chatMode,
                modifier = Modifier.weight(1f),
                onClick = onChatModeChange,
            )
            AiModeChip(
                text = "创造模式",
                icon = Icons.Rounded.Build,
                value = "creative",
                current = chatMode,
                modifier = Modifier.weight(1f),
                onClick = onChatModeChange,
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun AiModeChip(
    text: String,
    icon: ImageVector,
    value: String,
    current: String,
    modifier: Modifier = Modifier,
    onClick: (String) -> Unit,
) {
    val selected = value == current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Espresso else CreamMuted)
            .clickable { onClick(value) }
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) CreamSurface else Mocha,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) CreamSurface else Mocha,
        )
    }
}

@Composable
private fun CreativeWorkbench(
    features: List<NovaFeature>,
    plugins: List<NovaPlugin>,
    tipsDismissed: Boolean,
    onDismissTips: () -> Unit,
    onShowTips: () -> Unit,
    busy: Boolean,
    onRun: (NovaFeature) -> Unit,
    onDelete: (NovaFeature) -> Unit,
    onOpenPlugin: (NovaPlugin) -> Unit,
    onDeletePlugin: (NovaPlugin) -> Unit,
) {
    val showFeatureSection = features.isNotEmpty() || !tipsDismissed
    val showPluginSection = plugins.isNotEmpty() || !tipsDismissed
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp),
    ) {
        if (!showFeatureSection && !showPluginSection) {
            // Tips collapsed and nothing created yet: keep only one slim row so messages get the space.
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("我的创造 · 我的插件", style = MaterialTheme.typography.titleSmall, color = Espresso)
                Spacer(Modifier.weight(1f))
                CreativeTipLink("显示提示", onShowTips)
            }
        } else {
            if (showFeatureSection) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("我的创造", style = MaterialTheme.typography.titleSmall, color = Espresso)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (features.isEmpty()) "让 AI 给自己造功能" else "${features.size} 个 · 点卡片运行",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mocha,
                    )
                    Spacer(Modifier.weight(1f))
                    if (!tipsDismissed) {
                        CreativeTipLink("收起提示", onDismissTips)
                    } else if (features.isEmpty()) {
                        CreativeTipLink("显示提示", onShowTips)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (features.isEmpty()) {
                    CreativeHintBox("直接告诉 AI 你想要的新功能，例如「做一个一键切深色＋蓝色的夜间模式按钮」或「做一个启动 VPN 后顺便测速的快捷功能」。创造模式下它会自动设计并保存到「我的创造」，点击卡片即可运行。")
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                    ) {
                        items(features, key = { it.id }) { feature ->
                            CreativeFeatureCard(
                                feature = feature,
                                busy = busy,
                                onRun = { onRun(feature) },
                                onDelete = { onDelete(feature) },
                            )
                        }
                    }
                }
            }
            if (showFeatureSection && showPluginSection) Spacer(Modifier.height(8.dp))
            if (showPluginSection) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Build, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("我的插件", style = MaterialTheme.typography.titleSmall, color = Espresso)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (plugins.isEmpty()) "AI 写代码造出的真插件 · 重启仍在" else "${plugins.size} 个 · 点卡片打开运行",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mocha,
                    )
                    Spacer(Modifier.weight(1f))
                    if (tipsDismissed && plugins.isEmpty()) {
                        CreativeTipLink("显示提示", onShowTips)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (plugins.isEmpty()) {
                    CreativeHintBox("想要带界面、有真实代码逻辑的新功能？对 AI 说「用 create_plugin 给我做一个节点仪表盘插件」之类。AI 会写 HTML/CSS/JS 源码保存为插件，点击卡片在沙箱里运行；脚本出错会自动停用，避免崩溃。")
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                    ) {
                        items(plugins, key = { it.id }) { plugin ->
                            CreativePluginCard(
                                plugin = plugin,
                                onOpen = { onOpenPlugin(plugin) },
                                onDelete = { onDeletePlugin(plugin) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreativeTipLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = CaramelDeep,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}

@Composable
private fun CreativeHintBox(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(CreamSurface)
            .border(1.dp, OutlineSoft, RoundedCornerShape(18.dp))
            .padding(12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
        )
    }
}

@Composable
private fun CreativePluginCard(
    plugin: NovaPlugin,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val enabled = plugin.enabled
    Column(
        modifier = Modifier
            .width(204.dp)
            .clip(shape)
            .background(if (enabled) CreamSurface else CreamMuted)
            .border(1.dp, if (enabled) OutlineSoft else Rose, shape)
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(32.dp).clip(CircleShape).background(PeachSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(plugin.icon.ifBlank { "🧩" }, fontSize = 18.sp)
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plugin.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) Espresso else Mocha,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "v${plugin.version} · " + if (enabled) "代码插件 · 沙箱运行" else "已自动停用",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) CaramelDeep else RoseDeep,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "删除自造插件 ${plugin.name}",
                    tint = Latte,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = plugin.description.ifBlank { "AI 自造插件 · 点击在 Nova 沙箱里打开" },
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 6.dp),
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = if (enabled) {
                "点击打开" + if (plugin.runCount > 0) " · 已打开 ${plugin.runCount} 次" else ""
            } else {
                "⚠ " + (plugin.lastError?.take(32) ?: "上次运行出错，点击查看")
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) CaramelDeep else RoseDeep,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 6.dp),
        )
    }
}

@Composable
private fun CreativeFeatureCard(
    feature: NovaFeature,
    busy: Boolean,
    onRun: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .width(196.dp)
            .clip(shape)
            .background(CreamSurface)
            .border(1.dp, OutlineSoft, shape)
            .clickable(enabled = !busy, onClick = onRun)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(32.dp).clip(CircleShape).background(PeachSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(feature.icon.ifBlank { "✨" }, fontSize = 18.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = feature.name,
                style = MaterialTheme.typography.titleSmall,
                color = Espresso,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "删除自造功能 ${feature.name}",
                    tint = Latte,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = feature.description.ifBlank { feature.steps.joinToString(" → ") { it.tool } },
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 6.dp),
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = if (busy) "当前有任务进行中…" else "点击运行 · ${feature.steps.size} 步" + if (feature.runCount > 0) " · 已运行 ${feature.runCount} 次" else "",
            style = MaterialTheme.typography.labelSmall,
            color = CaramelDeep,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeaderCircleButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(CreamSurface)
            .border(1.dp, OutlineSoft, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Espresso, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ProviderConfigBanner(
    text: String,
    onConfigure: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Butter)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PastelIcon(
            icon = Icons.Rounded.Key,
            tint = CaramelDeep,
            background = CreamSurface,
            size = 34.dp,
            iconSize = 17.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Espresso,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        PillButton(
            text = "去配置",
            onClick = onConfigure,
            containerColor = CreamSurface,
        )
    }
}

// ---------------------------------------------------------------------------- welcome hero

@Composable
private fun WelcomeHero(
    avatarRef: String,
    onOpenAvatar: () -> Unit,
    busy: Boolean,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(onClick = onOpenAvatar)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AiAvatar(avatarRef = avatarRef, size = 96.dp)
                Spacer(Modifier.height(4.dp))
                Text("点我换头像", style = MaterialTheme.typography.labelSmall, color = Latte)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "你好，我是你的 AI 管家",
                style = MaterialTheme.typography.headlineMedium,
                color = Espresso,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "我可以读日志、改路由、调 DNS、切换节点，并直接让设置生效。",
                style = MaterialTheme.typography.bodyMedium,
                color = Mocha,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = "试试这样问",
                style = MaterialTheme.typography.labelMedium,
                color = Latte,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, bottom = 8.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                aiSuggestions().forEach { suggestion ->
                    SuggestionChip(
                        suggestion = suggestion,
                        enabled = !busy,
                        onClick = { onSuggestion(suggestion.text) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestionChip(
    suggestion: AiSuggestion,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(CreamSurface)
            .border(1.dp, OutlineSoft, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PastelIcon(
            icon = suggestion.icon,
            tint = suggestion.tint,
            background = suggestion.background,
            size = 32.dp,
            iconSize = 16.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = suggestion.text,
            style = MaterialTheme.typography.bodyMedium,
            color = Espresso,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Latte,
            modifier = Modifier.size(16.dp),
        )
    }
}

// ---------------------------------------------------------------------------- messages

@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    avatarRef: String,
    actionsEnabled: Boolean,
    canRegenerate: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onToolCallClick: (ToolCall) -> Unit,
    onToolResultClick: (ChatMessage) -> Unit,
) {
    when (message.role) {
        "user" -> UserBubble(
            message = message,
            actionsEnabled = actionsEnabled,
            onCopy = onCopy,
            onEdit = onEdit,
        )
        "assistant" -> AssistantBubble(
            message = message,
            avatarRef = avatarRef,
            actionsEnabled = actionsEnabled,
            canRegenerate = canRegenerate,
            onCopy = onCopy,
            onRegenerate = onRegenerate,
            onToolCallClick = onToolCallClick,
        )
        "tool" -> ToolResultCard(message = message, onClick = { onToolResultClick(message) })
    }
}

/** Small, quiet text actions under a message bubble. */
@Composable
private fun MessageActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Mocha,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Mocha,
        )
    }
}

@Composable
private fun UserBubble(
    message: ChatMessage,
    actionsEnabled: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 42.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyLarge,
                color = Espresso,
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = 24.dp,
                            topEnd = 24.dp,
                            bottomStart = 24.dp,
                            bottomEnd = 8.dp,
                        ),
                    )
                    .background(Peach)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
            if (actionsEnabled) {
                Row(
                    modifier = Modifier.padding(top = 1.dp, end = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MessageActionButton(icon = Icons.Rounded.ContentCopy, label = "复制", onClick = onCopy)
                    MessageActionButton(icon = Icons.Rounded.Edit, label = "修改", onClick = onEdit)
                }
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    message: ChatMessage,
    avatarRef: String,
    actionsEnabled: Boolean,
    canRegenerate: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onToolCallClick: (ToolCall) -> Unit,
) {
    val isError = message.error
    val hasText = message.content.isNotBlank()
    val hasCalls = message.toolCalls.isNotEmpty()
    if (!isError && !hasText && !hasCalls) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (isError) {
            PastelIcon(
                icon = Icons.Rounded.ErrorOutline,
                tint = RoseDeep,
                background = Rose,
                size = 28.dp,
                iconSize = 14.dp,
                modifier = Modifier.padding(top = 2.dp),
            )
        } else {
            AiAvatar(avatarRef = avatarRef, size = 28.dp, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = Alignment.Start,
        ) {
            Column(
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = 8.dp,
                            topEnd = 22.dp,
                            bottomStart = 22.dp,
                            bottomEnd = 22.dp,
                        ),
                    )
                    .background(if (isError) Rose else CreamSurface)
                    .padding(horizontal = 15.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isError) {
                    Text(
                        text = message.content.ifBlank { "请求失败，请稍后重试，或检查服务商配置。" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Espresso,
                    )
                } else if (hasText) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Espresso,
                    )
                }
                if (hasCalls) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.toolCalls.forEach { call ->
                            ToolCallChip(call = call, onClick = { onToolCallClick(call) })
                        }
                    }
                }
            }
            if (actionsEnabled && (hasText || isError || canRegenerate)) {
                Row(
                    modifier = Modifier.padding(top = 1.dp, start = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (hasText || isError) {
                        MessageActionButton(icon = Icons.Rounded.ContentCopy, label = "复制", onClick = onCopy)
                    }
                    if (canRegenerate) {
                        MessageActionButton(icon = Icons.Rounded.Refresh, label = "重新回答", onClick = onRegenerate)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCallChip(call: ToolCall, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(CreamBg)
            .border(1.dp, OutlineSoft, shape)
            .clickable(onClick = onClick)
            .padding(start = 9.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Build,
            contentDescription = null,
            tint = CaramelDeep,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "调用工具 · ${call.name}",
            style = MaterialTheme.typography.labelMedium,
            color = Espresso,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToolResultCard(
    message: ChatMessage,
    onClick: () -> Unit,
) {
    val isError = message.error
    val shape = RoundedCornerShape(20.dp)
    val preview = remember(message.content) { toolResultPreview(message.content) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 30.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(shape)
                .background(CreamSurface)
                .border(1.dp, if (isError) Rose else OutlineSoft, shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PastelIcon(
                icon = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Build,
                tint = if (isError) RoseDeep else SageDeep,
                background = if (isError) Rose else Sage,
                size = 30.dp,
                iconSize = 15.dp,
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = "工具结果 · ${message.toolName ?: "工具"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Mocha,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) Danger else Espresso,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "查看完整工具结果",
                tint = Latte,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun StreamingBubble(avatarRef: String, text: String, status: String, reasoning: String = "") {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AiAvatar(avatarRef = avatarRef, size = 28.dp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = 8.dp,
                        topEnd = 22.dp,
                        bottomStart = 22.dp,
                        bottomEnd = 22.dp,
                    ),
                )
                .background(CreamSurface)
                .padding(horizontal = 15.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Espresso,
                )
            }
            if (text.isBlank() && reasoning.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CreamMuted)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "思考过程（实时）",
                        style = MaterialTheme.typography.labelSmall,
                        color = CaramelDeep,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = reasoning.takeLast(900),
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                        maxLines = 12,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (text.isBlank()) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = Caramel,
                        strokeWidth = 2.dp,
                    )
                } else {
                    TypingDots()
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    color = Mocha,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typingIndicator")
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 600,
                        delayMillis = index * 160,
                        easing = LinearEasing,
                    ),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "typingDot$index",
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Caramel.copy(alpha = alpha)),
            )
        }
    }
}

// ---------------------------------------------------------------------------- input bar

@Composable
private fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    busy: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val canSend = value.isNotBlank() && !busy
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = CreamSurface,
        border = BorderStroke(1.dp, OutlineSoft),
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 11.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Espresso),
                cursorBrush = SolidColor(Caramel),
                maxLines = 5,
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                text = "问问 AI 管家，比如：把 google.com 改成走代理…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Latte,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .padding(bottom = 3.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                .background(if (canSend || busy) Ink else CreamMuted)
                    .clickable(enabled = canSend || busy) {
                        if (busy) onStop() else onSend()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (busy) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                    contentDescription = if (busy) "停止生成" else "发送",
                    tint = if (canSend || busy) Color.White else Latte,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun EditMessageDialog(
    original: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by remember(original) { mutableStateOf(original) }
    val canSave = draft.isNotBlank()
    NovaDialog(
        title = "修改消息",
        onDismiss = onDismiss,
        confirmText = "保存并重新生成",
        confirmEnabled = canSave,
        onConfirm = { if (canSave) onConfirm(draft.trim()) },
    ) {
        Text(
            text = "修改后将从此消息重新生成回答，后面的回复和工具记录会被移除，且无法恢复。",
            style = MaterialTheme.typography.bodySmall,
            color = Mocha,
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp, max = 230.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CreamBg)
                .border(1.dp, OutlineSoft, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Espresso),
            cursorBrush = SolidColor(Caramel),
        )
    }
}

// ---------------------------------------------------------------------------- tool detail dialog

@Composable
private fun ToolDetailDialog(
    title: String,
    toolName: String,
    body: String,
    error: Boolean,
    onDismiss: () -> Unit,
) {
    NovaDialog(title = title, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PastelIcon(
                icon = if (error) Icons.Rounded.ErrorOutline else Icons.Rounded.Build,
                tint = if (error) RoseDeep else CaramelDeep,
                background = if (error) Rose else Butter,
                size = 34.dp,
                iconSize = 17.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "工具",
                    style = MaterialTheme.typography.labelSmall,
                    color = Latte,
                )
                Text(
                    text = toolName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CreamBg)
                .border(1.dp, OutlineSoft, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error) Danger else Espresso,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------- small helpers

private fun toolResultPreview(content: String): String {
    val flat = content.replace(whitespaceRegex, " ").trim()
    if (flat.isEmpty()) return "（无输出）"
    return if (flat.length > 120) flat.take(120).trimEnd() + "…" else flat
}

private fun prettyJson(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "{}"
    return runCatching { JSONObject(trimmed).toString(2) }.getOrElse { raw }
}

// ============================================================== v1.3 conversations & models

@Composable
private fun SessionsDialog(
    sessions: List<ChatSession>,
    activeId: String,
    onDismiss: () -> Unit,
    onNew: () -> Unit,
    onSwitch: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val ordered = sessions.sortedByDescending { it.updatedAt }
    var pendingDelete by remember { mutableStateOf<ChatSession?>(null) }
    NovaDialog(
        title = "对话记录",
        onDismiss = onDismiss,
        confirmText = "开启新对话",
        onConfirm = onNew,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "每次「开启新对话」都会新建一条记录，旧对话保存在这里，随时点一下切换；不需要的对话可以单独删除。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ordered.isEmpty()) {
                    Text("还没有对话记录", style = MaterialTheme.typography.bodyMedium, color = Mocha)
                }
                ordered.forEach { session ->
                    val active = session.id == activeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) PeachSoft else CreamBg)
                            .border(1.dp, if (active) Peach else OutlineSoft, RoundedCornerShape(18.dp))
                            .clickable { onSwitch(session.id) }
                            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title.ifBlank { "新对话" },
                                style = MaterialTheme.typography.titleSmall,
                                color = Espresso,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${session.messages.size} 条消息 · ${formatSessionTime(session.updatedAt)}" + if (active) " · 当前" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mocha,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { pendingDelete = session }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除对话「${session.title}」",
                                tint = RoseDeep,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    pendingDelete?.let { target ->
        val targetTitle = target.title.ifBlank { "新对话" }
        NovaDialog(
            title = "删除对话",
            onDismiss = { pendingDelete = null },
            confirmText = "删除",
            onConfirm = {
                pendingDelete = null
                onDelete(target.id)
            },
        ) {
            Text(
                text = "将永久删除这条对话及其全部消息，无法恢复。",
                style = MaterialTheme.typography.bodyMedium,
                color = Espresso,
            )
            Text(
                text = targetTitle,
                style = MaterialTheme.typography.titleSmall,
                color = Espresso,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatSessionTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
private fun ThinkingLevelDialog(
    current: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var selected by remember { mutableStateOf(current) }
    val descriptions = mapOf(
        "auto" to "不发送思考参数，使用模型 / 服务商的默认行为",
        "off" to "关闭思考，或降到最低推理开销（最快）",
        "low" to "轻量思考：速度优先",
        "medium" to "中等思考：速度与推理深度平衡",
        "high" to "深度思考：适合复杂排查，更慢也更耗 token",
    )
    NovaDialog(
        title = "AI 思考档位",
        onDismiss = onDismiss,
        confirmText = "应用",
        onConfirm = { onPick(selected) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "让模型回答前多“想”一会儿。档位越高通常越慢、消耗 token 越多；修改后下一轮对话生效。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            REASONING_LEVELS.forEach { (id, label) ->
                val isSelected = selected == id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) PeachSoft else CreamBg)
                        .border(1.dp, if (isSelected) Peach else OutlineSoft, RoundedCornerShape(16.dp))
                        .clickable { selected = id }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Ink else CreamMuted)
                            .border(1.dp, if (isSelected) Ink else OutlineSoft, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleSmall, color = Espresso)
                        Text(descriptions[id].orEmpty(), style = MaterialTheme.typography.bodySmall, color = Mocha)
                    }
                }
            }
            Text(
                "映射方式：DeepSeek V4 → thinking 开关 + reasoning_effort；OpenAI 推理模型（GPT-6 / GPT-5.x / o 系列）→ reasoning_effort；Claude 5.x / Fable / Mythos → output_config.effort（思考为自适应，无法完全关闭，关闭即最低档）；旧版 Claude 4.x → thinking budget；Gemini 4 / 3.x → thinkingLevel（不支持关闭，关闭即 LOW）；Gemini 2.5 → thinkingBudget。部分第三方中转或非推理模型不支持这些参数，如报参数错误请改用「自动」。",
                style = MaterialTheme.typography.labelSmall,
                color = Mocha,
            )
        }
    }
}

@Composable
private fun ModelPickerDialog(
    ai: AiSettings,
    activeProvider: AiProvider?,
    onDismiss: () -> Unit,
    onPick: (AiProvider, String) -> Unit,
) {
    // Preset providers first (newest mainstream services at the front), generic custom entry last.
    val providers = remember(ai.providers) { ai.providers.sortedBy { if (it.id == "custom") 1 else 0 } }
    var selectedId by remember { mutableStateOf(activeProvider?.id ?: providers.firstOrNull()?.id.orEmpty()) }
    val provider = providers.firstOrNull { it.id == selectedId } ?: activeProvider ?: providers.firstOrNull()
    var models by remember(provider?.id) {
        mutableStateOf(provider?.let { modelListFor(it, ai.modelOrder[it.id].orEmpty()) }.orEmpty())
    }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val modelsState = rememberUpdatedState(models)
    val draggingState = rememberUpdatedState(draggingIndex)
    val rowHeight = 58.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CreamBg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("选择模型", style = MaterialTheme.typography.headlineMedium, color = Espresso)
                        Text(
                            "内置 26 家主流服务商，模型按厂商目录分组；也可在服务商编辑里手动输入目录外的新模型",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭模型选择", tint = Espresso)
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(providers, key = { it.id }) { p ->
                        val isSelected = p.id == provider?.id
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isSelected) Ink else CreamSurface)
                                .border(1.dp, if (isSelected) Ink else OutlineSoft, RoundedCornerShape(50))
                                .clickable {
                                    selectedId = p.id
                                    draggingIndex = -1
                                    dragOffset = 0f
                                }
                                .padding(start = 5.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProviderLogo(providerId = p.id, size = 22.dp, logoFraction = 0.72f)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) Color.White else Espresso,
                                maxLines = 1,
                            )
                        }
                    }
                }

                val p = provider
                if (p == null) {
                    Text("还没有可用的服务商，请先到服务商里添加。", style = MaterialTheme.typography.bodyMedium, color = Mocha, modifier = Modifier.padding(20.dp))
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProviderLogo(providerId = p.id, size = 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = Espresso, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (p.apiKey.isBlank()) "尚未配置 API Key · 选中后请到服务商里填写" else "API Key 已配置 · ${p.model.ifBlank { "未设置模型" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.apiKey.isBlank()) CaramelDeep else Mocha,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.DragIndicator, contentDescription = null, tint = CaramelDeep, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "长按任意模型行拖动排序（仅当前服务商）· 点一下切换模型 · 共 ${models.size} 个",
                            style = MaterialTheme.typography.labelSmall,
                            color = Mocha,
                        )
                    }
                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        // Generous bottom padding guarantees the final row (e.g. o1) can always be
                        // scrolled fully above the gesture navigation bar, even on OEM ROMs where
                        // dialog window insets are reported late or not at all.
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 96.dp),
                    ) {
                        itemsIndexed(models, key = { _, model -> "${p.id}::$model" }) { index, model ->
                            val isDragging = draggingIndex == index
                            val isCurrent = ai.activeId == p.id && p.model == model
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight)
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isDragging) dragOffset else 0f
                                        val scale = if (isDragging) 1.02f else 1f
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .background(if (isDragging) CreamSurface else Color.Transparent, RoundedCornerShape(18.dp))
                                    .then(if (isDragging) Modifier.border(1.dp, Caramel, RoundedCornerShape(18.dp)) else Modifier)
                                    .pointerInput(p.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggingIndex = index
                                                dragOffset = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val cur = draggingState.value
                                                if (cur < 0) return@detectDragGesturesAfterLongPress
                                                dragOffset += dragAmount.y
                                                val list = modelsState.value
                                                if (dragOffset > rowHeightPx * 0.55f && cur < list.lastIndex) {
                                                    val m = list.toMutableList()
                                                    val tmp = m[cur]
                                                    m[cur] = m[cur + 1]
                                                    m[cur + 1] = tmp
                                                    models = m
                                                    draggingIndex = cur + 1
                                                    dragOffset -= rowHeightPx
                                                } else if (dragOffset < -rowHeightPx * 0.55f && cur > 0) {
                                                    val m = list.toMutableList()
                                                    val tmp = m[cur]
                                                    m[cur] = m[cur - 1]
                                                    m[cur - 1] = tmp
                                                    models = m
                                                    draggingIndex = cur - 1
                                                    dragOffset += rowHeightPx
                                                }
                                            },
                                            onDragEnd = {
                                                val finalOrder = modelsState.value
                                                draggingIndex = -1
                                                dragOffset = 0f
                                                NovaGraph.repo.updateAi { it.copy(modelOrder = it.modelOrder + (p.id to finalOrder)) }
                                            },
                                            onDragCancel = {
                                                draggingIndex = -1
                                                dragOffset = 0f
                                            },
                                        )
                                    }
                                    .clickable { onPick(p, model) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isCurrent) Caramel else Color.Transparent),
                                )
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    text = model,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Espresso,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isCurrent) {
                                    Text("当前", style = MaterialTheme.typography.labelSmall, color = CaramelDeep)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Icon(
                                    imageVector = Icons.Rounded.DragIndicator,
                                    contentDescription = "长按拖动排序 $model",
                                    tint = Mocha,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiAvatarDialog(
    avatarRef: String,
    hasCustom: Boolean,
    onDismiss: () -> Unit,
    onPickGallery: () -> Unit,
    onReset: () -> Unit,
) {
    NovaDialog(
        title = "AI 管家头像",
        onDismiss = onDismiss,
        confirmText = "从相册选择头像",
        onConfirm = onPickGallery,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AiAvatar(avatarRef = avatarRef, size = 92.dp)
            Text(
                if (hasCustom) "当前正在使用你上传的头像" else "当前是默认的暖色星标头像",
                style = MaterialTheme.typography.titleSmall,
                color = Espresso,
            )
            Text(
                "换上的头像会显示在 AI 页顶部、空白欢迎页和每条 AI 回复旁边，仅保存在本机。也可以继续沿用首页右上角的 AI 头像。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
                textAlign = TextAlign.Center,
            )
            if (hasCustom) {
                PillButton(
                    text = "恢复默认头像",
                    selected = false,
                    onClick = onReset,
                    containerColor = CreamMuted,
                )
            }
        }
    }
}
