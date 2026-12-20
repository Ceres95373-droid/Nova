package com.nova.toolbox.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.AiProvider
import com.nova.toolbox.data.DEFAULT_SYSTEM_PROMPT
import com.nova.toolbox.ui.components.NovaDialog
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PastelIcon
import com.nova.toolbox.ui.components.ProviderLogo
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.TagPill
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------- provider dialog

private data class ProviderKindUi(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val background: Color,
)

@Composable
private fun providerKinds(): List<ProviderKindUi> = listOf(
    ProviderKindUi("openai", "OpenAI 兼容", Icons.Rounded.AutoAwesome, CaramelDeep, Butter),
    ProviderKindUi("anthropic", "Anthropic", Icons.Rounded.SmartToy, LilacDeep, Lilac),
    ProviderKindUi("gemini", "Gemini", Icons.Rounded.Bolt, MistDeep, Mist),
)

@Composable
private fun kindUi(kind: String): ProviderKindUi {
    val kinds = providerKinds()
    return kinds.firstOrNull { it.id == kind } ?: kinds.first()
}

/**
 * Manage AI service providers: switch the active one, edit credentials and add
 * custom OpenAI-compatible endpoints. Opened from the AI screen header pill or
 * the "API Key missing" banner.
 */
@Composable
fun ProviderDialog(onDismiss: () -> Unit) {
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val ai = data.ai
    val providers = ai.providers

    var editing by remember { mutableStateOf<AiProvider?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<AiProvider?>(null) }
    var showPromptEditor by remember { mutableStateOf(false) }

    val currentEditing = editing
    val currentDeleting = deleting
    when {
        currentEditing != null -> {
            ProviderEditorDialog(
                initial = currentEditing,
                isNew = editingIsNew,
                onDismiss = {
                    editing = null
                    editingIsNew = false
                },
                onSaved = { saved ->
                    NovaGraph.repo.upsertProvider(saved)
                    if (editingIsNew) NovaGraph.repo.setActiveProvider(saved.id)
                    editing = null
                    editingIsNew = false
                },
            )
        }

        showPromptEditor -> {
            SystemPromptDialog(onDismiss = { showPromptEditor = false })
        }

        currentDeleting != null -> {
            NovaDialog(
                title = "删除服务商？",
                onDismiss = { deleting = null },
                confirmText = "删除",
                onConfirm = {
                    NovaGraph.repo.removeProvider(currentDeleting.id)
                    deleting = null
                },
            ) {
                Text(
                    text = "将从列表中移除“${currentDeleting.name}”。如果它正在使用中，会自动切换到其它服务商，删除后无法恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Mocha,
                )
            }
        }

        else -> {
            ProviderListDialog(
                providers = providers,
                activeId = ai.activeId,
                onDismiss = onDismiss,
                onSelect = { id -> NovaGraph.repo.setActiveProvider(id) },
                onEdit = { provider ->
                    editing = provider
                    editingIsNew = false
                },
                onAdd = {
                    val now = System.currentTimeMillis()
                    editing = AiProvider(
                        id = "custom-$now",
                        name = "自定义",
                        kind = "openai",
                        baseUrl = "",
                        apiKey = "",
                        model = "",
                    )
                    editingIsNew = true
                },
                onDelete = { provider -> deleting = provider },
                onEditSystemPrompt = { showPromptEditor = true },
            )
        }
    }
}

@Composable
private fun ProviderListDialog(
    providers: List<AiProvider>,
    activeId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onEdit: (AiProvider) -> Unit,
    onAdd: () -> Unit,
    onDelete: (AiProvider) -> Unit,
    onEditSystemPrompt: () -> Unit,
) {
    // Mirrors AiSettings.activeProvider(): fall back to the first provider when
    // activeId doesn't match anything.
    val effectiveActiveId = providers.firstOrNull { it.id == activeId }?.id ?: providers.firstOrNull()?.id

    NovaDialog(
        title = "AI 服务商",
        onDismiss = onDismiss,
        confirmText = "完成",
        onConfirm = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "点一下就能切换对话使用的服务商，右侧可以编辑或删除。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            providers.forEach { provider ->
                ProviderRow(
                    provider = provider,
                    active = provider.id == effectiveActiveId,
                    canDelete = providers.size > 1,
                    onSelect = { onSelect(provider.id) },
                    onEdit = { onEdit(provider) },
                    onDelete = { onDelete(provider) },
                )
            }
            // Add a custom OpenAI-compatible provider.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(CreamBg)
                    .border(1.dp, OutlineSoft, RoundedCornerShape(50))
                    .clickable(onClick = onAdd)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = CaramelDeep,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "添加自定义服务商",
                    style = MaterialTheme.typography.labelLarge,
                    color = Espresso,
                )
            }
            // System prompt entry.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(CreamBg)
                    .clickable(onClick = onEditSystemPrompt)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PastelIcon(
                    icon = Icons.Rounded.Tune,
                    tint = LilacDeep,
                    background = Lilac,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "系统提示词",
                        style = MaterialTheme.typography.titleSmall,
                        color = Espresso,
                    )
                    Text(
                text = "定义 AI 管家的角色与做事方式",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mocha,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "编辑系统提示词",
                    tint = Latte,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ProviderRow(
    provider: AiProvider,
    active: Boolean,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val kind = kindUi(provider.kind)
    val keyConfigured = provider.apiKey.isNotBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) PeachSoft else CreamBg)
            .border(1.dp, if (active) Peach else OutlineSoft, shape)
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderLogo(providerId = provider.id, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = provider.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) {
                    Spacer(Modifier.width(6.dp))
                TagPill(text = "使用中", container = Ink, content = Color.White)
                }
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = "${kind.label} · ${provider.model.ifBlank { "未设置模型" }}",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (keyConfigured) Icons.Rounded.Check else Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (keyConfigured) SageDeep else CaramelDeep,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = if (keyConfigured) "API Key 已配置" else "API Key 未配置",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (keyConfigured) SageDeep else CaramelDeep,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "编辑 ${provider.name}",
                tint = Mocha,
                modifier = Modifier.size(17.dp),
            )
        }
        if (canDelete) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "删除 ${provider.name}",
                    tint = Danger,
                    modifier = Modifier.size(17.dp),
                )
            }
        } else {
            Spacer(Modifier.width(6.dp))
        }
    }
}

// ---------------------------------------------------------------------------- provider editor

@Composable
private fun ProviderEditorDialog(
    initial: AiProvider,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSaved: (AiProvider) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var kind by remember(initial.id) { mutableStateOf(initial.kind) }
    var baseUrl by remember(initial.id) { mutableStateOf(initial.baseUrl) }
    var model by remember(initial.id) { mutableStateOf(initial.model) }
    var apiKey by remember(initial.id) { mutableStateOf(initial.apiKey) }
    var showKey by remember(initial.id) { mutableStateOf(false) }
    var showErrors by remember(initial.id) { mutableStateOf(false) }
    var testing by remember(initial.id) { mutableStateOf(false) }
    var testMessage by remember(initial.id) { mutableStateOf<String?>(null) }
    var testFailed by remember(initial.id) { mutableStateOf(false) }

    // The object that would be saved. "测试连接" uses this draft, not the
    // persisted provider, so a new key/endpoint can be verified before saving.
    val edited = initial.copy(
        name = name.trim(),
        kind = kind,
        baseUrl = baseUrl.trim(),
        model = model.trim(),
        apiKey = apiKey.trim(),
    )
    val missingFields = buildList {
        if (name.isBlank()) add("名称")
        if (baseUrl.isBlank()) add("接口地址")
        if (model.isBlank()) add("模型")
    }
    val fieldsReady = missingFields.isEmpty()
    val canTest = !testing && fieldsReady

    NovaDialog(
        title = if (isNew) "添加自定义服务商" else "编辑服务商",
        onDismiss = onDismiss,
        confirmText = "保存",
        onConfirm = {
            if (fieldsReady) {
                onSaved(edited)
            } else {
                showErrors = true
                Toast.makeText(context, "请先填写：${missingFields.joinToString("、")}", Toast.LENGTH_SHORT).show()
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NovaTextField(
                value = name,
                onValueChange = {
                    name = it
                    testMessage = null
                },
                label = "显示名称",
                placeholder = "例如：我的中转站",
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "接口类型",
                    style = MaterialTheme.typography.labelMedium,
                    color = Mocha,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
            providerKinds().forEach { option ->
                        KindChip(
                            text = option.label,
                            selected = kind == option.id,
                            onClick = {
                                kind = option.id
                                testMessage = null
                            },
                        )
                    }
                }
            }
            NovaTextField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    testMessage = null
                },
                label = "接口地址",
                placeholder = "https://api.example.com/v1",
                keyboardType = KeyboardType.Uri,
            )
            NovaTextField(
                value = model,
                onValueChange = {
                    model = it
                    testMessage = null
                },
                label = "模型",
                placeholder = "例如：gpt-4o-mini",
            )
            NovaTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    testMessage = null
                },
                label = "API Key",
                placeholder = "sk-…",
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "隐藏 API Key" else "显示 API Key",
                            tint = Mocha,
                        )
                    }
                },
            )
            if (showErrors && !fieldsReady) {
                Text(
                    text = "请填写：${missingFields.joinToString("、")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Danger,
                )
            }
            if (apiKey.isBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = CaramelDeep,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "API Key 暂时为空，保存后需要补上才能正常对话。",
                        style = MaterialTheme.typography.bodySmall,
                        color = CaramelDeep,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillButton(
                    text = if (testing) "正在测试…" else "测试连接",
                    icon = if (testing) null else Icons.Rounded.Bolt,
                    onClick = {
                        if (canTest) {
                            testing = true
                            testMessage = null
                            testFailed = false
                            val candidate = edited
                            scope.launch {
                                try {
                                    val reply = NovaGraph.ai.testProvider(candidate).trim()
                                    val preview = reply.take(40).ifBlank { "服务已响应" }
                                    val success = "连接成功：$preview"
                                    testMessage = success
                                    testFailed = false
                                    Toast.makeText(context, success, Toast.LENGTH_SHORT).show()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    val reason = e.message?.trim()?.takeIf { it.isNotEmpty() } ?: "未知错误"
                                    val failure = "连接失败：$reason"
                                    testMessage = failure
                                    testFailed = true
                                    val toastText = if (failure.length > 180) failure.take(180) + "…" else failure
                                    Toast.makeText(context, toastText, Toast.LENGTH_LONG).show()
                                } finally {
                                    testing = false
                                }
                            }
                        }
                    },
                    enabled = canTest || testing,
                    containerColor = CreamBg,
                )
                if (testing) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Caramel,
                        strokeWidth = 2.dp,
                    )
                }
            }
            testMessage?.let { message ->
                val container = if (testFailed) Rose else Sage
                val tint = if (testFailed) RoseDeep else SageDeep
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(container)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = if (testFailed) Icons.Rounded.ErrorOutline else Icons.Rounded.Check,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (testFailed) RoseDeep else Espresso,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun KindChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
                    .background(if (selected) Ink else CreamBg)
                    .border(1.dp, if (selected) Ink else OutlineSoft, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else Espresso,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------- system prompt

@Composable
private fun SystemPromptDialog(onDismiss: () -> Unit) {
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(data.ai.systemPrompt) }

    NovaDialog(
        title = "系统提示词",
        onDismiss = onDismiss,
        confirmText = "保存",
        onConfirm = {
            val next = text.trim().ifEmpty { DEFAULT_SYSTEM_PROMPT }
            NovaGraph.repo.updateAi { it.copy(systemPrompt = next) }
            onDismiss()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "它作为系统消息发送给模型，决定 AI 管家如何理解任务、调用工具和回复你。留空保存会恢复默认内容。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            NovaTextField(
                value = text,
                onValueChange = { text = it },
                label = "系统提示词",
                singleLine = false,
                minLines = 6,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillButton(
                    text = "恢复默认",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = { text = DEFAULT_SYSTEM_PROMPT },
                    enabled = text.trim() != DEFAULT_SYSTEM_PROMPT,
                    containerColor = CreamBg,
                )
            }
        }
    }
}
