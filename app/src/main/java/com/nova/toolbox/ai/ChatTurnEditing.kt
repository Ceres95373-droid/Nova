package com.nova.toolbox.ai

import com.nova.toolbox.data.ChatMessage

/**
 * Pure history transforms behind the AI chat's edit / regenerate actions.
 *
 * Nova stores each turn as user message -> (optional tool-call assistant messages and tool results) -> final answer.
 * Editing a user message or retrying an answer therefore always truncates the history at that point, so an orphaned
 * tool result or stale assistant answer can never be replayed to the model.
 */

/**
 * Keeps every message before [messageId], replaces that user message with [newText], and drops everything after it.
 * Returns null when the text is blank or [messageId] is not a user message in [messages].
 */
internal fun editUserMessageForRegeneration(
    messages: List<ChatMessage>,
    messageId: String,
    newText: String,
    now: Long = System.currentTimeMillis(),
): List<ChatMessage>? {
    val text = newText.trim()
    if (text.isEmpty()) return null
    val index = messages.indexOfFirst { it.id == messageId && it.role == "user" }
    if (index < 0) return null
    val edited = messages[index].copy(content = text, createdAt = now)
    return messages.subList(0, index) + edited
}

/**
 * Keeps the history through the most recent user message and removes that turn's answer, partial streaming text,
 * error bubble and tool messages so the manager can request a fresh answer. Returns null when there is no user turn.
 */
internal fun historyForRegenerate(messages: List<ChatMessage>): List<ChatMessage>? {
    val index = messages.indexOfLast { it.role == "user" }
    if (index < 0) return null
    return messages.subList(0, index + 1)
}

/**
 * The final assistant answer of the latest turn is the only bubble that offers "regenerate".
 * Tool-call-only assistant messages (which carry toolCalls) are skipped; an error bubble with text is still retryable.
 */
internal fun regeneratableAssistantId(messages: List<ChatMessage>): String? {
    val lastUser = messages.indexOfLast { it.role == "user" }
    if (lastUser < 0) return null
    val answer = messages.indexOfLast { it.role == "assistant" && it.toolCalls.isEmpty() && it.content.isNotBlank() }
    if (answer < lastUser) return null
    return messages[answer].id
}
