package com.nova.toolbox.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Single source of truth for Nova's configuration. Everything is persisted to
 * SharedPreferences as JSON so the UI, VPN service and AI tools all share the
 * same state and survive process restarts.
 */
class NovaRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("nova_store", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val lock = Any()

    private val _data = MutableStateFlow(loadData())
    val data: StateFlow<NovaData> = _data.asStateFlow()

    private val initialChat = loadInitialChat()
    private val _sessions = MutableStateFlow(initialChat.sessions)
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()
    private val _activeSessionId = MutableStateFlow(initialChat.activeId)
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()
    private val _chat = MutableStateFlow(initialChat.messages)
    val chat: StateFlow<List<ChatMessage>> = _chat.asStateFlow()

    private val _snapshots = MutableStateFlow(loadSnapshots())
    val snapshots: StateFlow<List<SnapshotRecord>> = _snapshots.asStateFlow()
    private val _aiBaseline = MutableStateFlow(loadBaseline())
    val aiBaseline: StateFlow<SnapshotRecord?> = _aiBaseline.asStateFlow()
    private var currentTurnId: String = ""

    init {
        // Persist migrations (expanded AI catalog / new default prompt) once at startup.
        persist(_data.value)
        persistSessions(_sessions.value, _activeSessionId.value)
    }

    private fun loadData(): NovaData {
        val decoded = runCatching { json.decodeFromString<NovaData>(prefs.getString(KEY_DATA, "") ?: "") }
            .getOrElse { NovaData() }
        return migrate(decoded)
    }

    private fun migrate(data: NovaData): NovaData {
        var ai = data.ai
        if (ai.catalogVersion < AI_CATALOG_VERSION) {
            val existing = ai.providers.map { it.id }.toSet()
            val missing = defaultAiProviders().filter { it.id !in existing }
            val merged = ai.providers + missing
            // The generic "custom (OpenAI compatible)" entry is always the last provider chip/preset.
            // Older installs appended newly introduced presets after it, so normalise the order here.
            val custom = merged.firstOrNull { it.id == "custom" }
            val ordered = if (custom != null) merged.filterNot { it.id == "custom" } + custom else merged
            // Upgrade providers still sitting on an obsolete default to the Dec 2026 default.
            // Deliberately chosen (different) models and custom providers are left untouched.
            val upgraded = ordered.map { provider ->
                val legacy = LEGACY_DEFAULT_MODELS[provider.id]
                if (legacy != null && provider.model == legacy.first) provider.copy(model = legacy.second) else provider
            }
            ai = ai.copy(
                providers = upgraded,
                catalogVersion = AI_CATALOG_VERSION,
                // The model list changed substantially; old drag positions would bury the new models.
                modelOrder = if (ai.catalogVersion >= 3) ai.modelOrder else emptyMap(),
                // v1.4.2 speed: "auto" let DeepSeek V4 default to thinking-high with tools, making
                // every reply take tens of seconds. Existing untouched "auto" users move to "off";
                // an explicitly chosen low/medium/high level is preserved.
                reasoningLevel = if (ai.catalogVersion < 4 && ai.reasoningLevel == "auto") "off" else ai.reasoningLevel,
            )
        }
        if (ai.promptVersion < AI_PROMPT_VERSION) {
            val oldDefault = ai.systemPrompt.startsWith(LEGACY_PROMPT_PREFIX) &&
                ai.systemPrompt.contains("调用 reload_engine 让它生效")
            ai = ai.copy(
                systemPrompt = if (ai.systemPrompt.isBlank() || oldDefault) DEFAULT_SYSTEM_PROMPT else ai.systemPrompt,
                promptVersion = AI_PROMPT_VERSION,
            )
        }
        // Older UI/AI versions could store detour="direct" on a DNS server. sing-box refuses
        // to start such a config ("detour to an empty direct outbound makes no sense"), so
        // clean the stored value; ConfigBuilder additionally never emits direct as detour.
        val oldDns = data.settings.dns
        val cleanedServers = oldDns.servers.map { server ->
            if (server.detour.trim().equals("direct", ignoreCase = true)) server.copy(detour = "") else server
        }
        val newSettings = if (cleanedServers != oldDns.servers) {
            data.settings.copy(dns = oldDns.copy(servers = cleanedServers))
        } else data.settings
        return if (ai == data.ai && newSettings == data.settings) data else data.copy(ai = ai, settings = newSettings)
    }

    private fun loadChat(): List<ChatMessage> =
        runCatching { json.decodeFromString<List<ChatMessage>>(prefs.getString(KEY_CHAT, "") ?: "") }
            .getOrElse { emptyList() }

    private fun loadInitialChat(): InitialChat {
        val stored = runCatching { json.decodeFromString<List<ChatSession>>(prefs.getString(KEY_SESSIONS, "") ?: "") }
            .getOrElse { emptyList() }
        val sessions = if (stored.isNotEmpty()) stored.toMutableList() else {
            val legacy = loadChat()
            val title = legacy.firstOrNull { it.role == "user" }?.content?.trim()?.replace('\n', ' ')?.take(24)
                ?.ifBlank { null } ?: "之前的对话"
            mutableListOf(ChatSession(title = if (legacy.isEmpty()) "新对话" else title, messages = legacy))
        }
        val storedActive = prefs.getString(KEY_ACTIVE_SESSION, "") ?: ""
        val activeId = sessions.firstOrNull { it.id == storedActive }?.id ?: sessions.first().id
        val messages = sessions.first { it.id == activeId }.messages
        return InitialChat(sessions, activeId, messages)
    }

    private fun loadSnapshots(): List<SnapshotRecord> =
        runCatching { json.decodeFromString<List<SnapshotRecord>>(prefs.getString(KEY_SNAPSHOTS, "") ?: "") }
            .getOrElse { emptyList() }

    private fun loadBaseline(): SnapshotRecord? =
        runCatching { json.decodeFromString<SnapshotRecord>(prefs.getString(KEY_BASELINE, "") ?: "") }.getOrNull()

    private fun persist(data: NovaData) {
        prefs.edit().putString(KEY_DATA, json.encodeToString(data)).apply()
    }

    private fun persistSessions(sessions: List<ChatSession>, activeId: String) {
        prefs.edit()
            .putString(KEY_SESSIONS, json.encodeToString(sessions))
            .putString(KEY_ACTIVE_SESSION, activeId)
            .apply()
    }

    private fun persistSnapshots(snapshots: List<SnapshotRecord>) {
        prefs.edit().putString(KEY_SNAPSHOTS, json.encodeToString(snapshots)).apply()
    }

    private fun persistBaseline(record: SnapshotRecord?) {
        val edit = prefs.edit()
        if (record == null) edit.remove(KEY_BASELINE) else edit.putString(KEY_BASELINE, json.encodeToString(record))
        edit.apply()
    }

    /** Starts a new AI user turn; snapshots created until the next call share this turn id. */
    fun beginAiTurn() {
        currentTurnId = newId()
    }

    /**
     * Atomically transform NovaData. When [label] is non-null a rollback snapshot
     * of the previous state is pushed before the mutation (used by AI tools).
     */
    fun update(label: String? = null, transform: (NovaData) -> NovaData): NovaData {
        synchronized(lock) {
            val old = _data.value
            val new = transform(old)
            if (new == old) return old
            if (label != null) {
                val now = System.currentTimeMillis()
                if (_aiBaseline.value == null) {
                    val baseline = SnapshotRecord("AI 修改前", now, json.encodeToString(old))
                    _aiBaseline.value = baseline
                    persistBaseline(baseline)
                }
                val snapshot = SnapshotRecord(label, now, json.encodeToString(old), currentTurnId)
                val snapshots = (listOf(snapshot) + _snapshots.value).take(MAX_SNAPSHOTS)
                _snapshots.value = snapshots
                persistSnapshots(snapshots)
            }
            _data.value = new
            persist(new)
            return new
        }
    }

    /**
     * Undoes ALL snapshot records produced during the most recent AI user turn: the oldest
     * snapshot of that turn holds the state from before the AI started changing things.
     */
    fun undoLastAiTurn(): String? {
        synchronized(lock) {
            val snapshots = _snapshots.value
            val first = snapshots.firstOrNull() ?: return null
            val group = if (first.turnId.isBlank()) listOf(first) else snapshots.takeWhile { it.turnId == first.turnId }
            val restorePoint = group.last()
            val restored = runCatching { json.decodeFromString<NovaData>(restorePoint.dataJson) }.getOrNull() ?: return null
            _data.value = restored
            persist(restored)
            val rest = snapshots.drop(group.size)
            _snapshots.value = rest
            persistSnapshots(rest)
            return first.label
        }
    }

    /** Compatibility wrapper: now reverts the complete latest AI turn rather than one tool call. */
    fun undoLastSnapshot(): String? = undoLastAiTurn()

    /**
     * Restores the state from before the first AI modification ever recorded since the last
     * clear, discarding every AI snapshot (turns are still limited to the latest 8 otherwise).
     */
    fun undoAllAiChanges(): String? {
        synchronized(lock) {
            val baseline = _aiBaseline.value ?: return null
            val restored = runCatching { json.decodeFromString<NovaData>(baseline.dataJson) }.getOrNull() ?: return null
            _data.value = restored
            persist(restored)
            _snapshots.value = emptyList()
            persistSnapshots(emptyList())
            _aiBaseline.value = null
            persistBaseline(null)
            return baseline.label
        }
    }

    fun clearSnapshots() {
        synchronized(lock) {
            _snapshots.value = emptyList()
            persistSnapshots(emptyList())
            _aiBaseline.value = null
            persistBaseline(null)
        }
    }

    // ------------------------------------------------------------------ profiles

    fun upsertProfile(profile: Profile) {
        update { data ->
            val exists = data.profiles.any { it.id == profile.id }
            data.copy(
                profiles = if (exists) data.profiles.map { if (it.id == profile.id) profile else it }
                else data.profiles + profile,
            )
        }
    }

    fun addProfiles(profiles: List<Profile>, subscriptionId: String? = null) {
        if (profiles.isEmpty()) return
        update { data ->
            val incoming = profiles.map { if (subscriptionId != null) it.copy(subscriptionId = subscriptionId) else it }
            val ids = incoming.map { it.id }.toSet()
            data.copy(profiles = data.profiles.filterNot { it.id in ids } + incoming)
        }
    }

    /**
     * Replaces all profiles belonging to a subscription with a fresh parse.
     * Deterministic profile IDs keep the current selection when a node is unchanged.
     */
    fun replaceSubscriptionProfiles(subscriptionId: String, profiles: List<Profile>) {
        update { data ->
            val old = data.profiles.filter { it.subscriptionId == subscriptionId }
            val kept = data.profiles.filterNot { it.subscriptionId == subscriptionId }
            val fresh = profiles.map { it.copy(subscriptionId = subscriptionId) }
            val freshIds = fresh.map { it.id }.toSet()
            val oldActive = old.firstOrNull { it.id == data.settings.activeProfileId }
            val newActive = when {
                data.settings.activeProfileId != null && oldActive == null -> data.settings.activeProfileId
                data.settings.activeProfileId != null && data.settings.activeProfileId in freshIds -> data.settings.activeProfileId
                oldActive != null && data.settings.activeProfileId !in freshIds ->
                    if (fresh.isEmpty()) kept.firstOrNull()?.id else fresh.first().id
                data.settings.activeProfileId == null -> null
                else -> fresh.firstOrNull { it.id == data.settings.activeProfileId }?.id
                    ?: oldActive?.let { active -> fresh.firstOrNull { it.name == active.name }?.id }
                    ?: fresh.firstOrNull()?.id
                    ?: kept.firstOrNull()?.id
            }
            data.copy(
                profiles = kept + fresh,
                settings = data.settings.copy(activeProfileId = newActive),
            )
        }
    }

    fun deleteProfile(id: String) {
        update { data ->
            val remaining = data.profiles.filterNot { it.id == id }
            data.copy(
                profiles = remaining,
                settings = if (data.settings.activeProfileId == id) {
                    data.settings.copy(activeProfileId = remaining.firstOrNull()?.id)
                } else data.settings,
            )
        }
    }

    fun setActiveProfile(id: String?) {
        update { data ->
            if (id != null && data.profiles.none { it.id == id }) data
            else data.copy(settings = data.settings.copy(activeProfileId = id))
        }
    }

    fun profile(id: String?): Profile? = id?.let { pid -> _data.value.profiles.firstOrNull { it.id == pid } }

    // ------------------------------------------------------------- subscriptions

    fun addSubscription(subscription: Subscription) {
        update { data ->
            data.copy(subscriptions = data.subscriptions.filterNot { it.id == subscription.id } + subscription)
        }
    }

    fun updateSubscription(id: String, transform: (Subscription) -> Subscription) {
        update { data ->
            data.copy(subscriptions = data.subscriptions.map { if (it.id == id) transform(it) else it })
        }
    }

    fun deleteSubscription(id: String) {
        update { data ->
            val removedProfileIds = data.profiles.filter { it.subscriptionId == id }.map { it.id }.toSet()
            val remaining = data.profiles.filterNot { it.subscriptionId == id }
            data.copy(
                subscriptions = data.subscriptions.filterNot { it.id == id },
                profiles = remaining,
                settings = if (data.settings.activeProfileId in removedProfileIds) {
                    data.settings.copy(activeProfileId = remaining.firstOrNull()?.id)
                } else data.settings,
            )
        }
    }

    // ------------------------------------------------------------------ settings

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        update { data -> data.copy(settings = transform(data.settings)) }
    }

    /** Theme, palette and per-page appearance. [label] non-null records an undo snapshot. */
    fun updateAppearance(label: String? = null, transform: (AppearanceSettings) -> AppearanceSettings) {
        update(label) { data -> data.copy(appearance = transform(data.appearance)) }
    }

    fun setMode(mode: String) {
        if (mode !in listOf("rule", "global", "direct")) return
        updateSettings { it.copy(mode = mode) }
    }

    fun setFinalOutbound(outbound: String) {
        if (outbound !in listOf("proxy", "direct")) return
        updateSettings { it.copy(finalOutbound = outbound) }
    }

    fun addRule(rule: RouteRule) {
        updateSettings { it.copy(rules = it.rules + rule) }
    }

    fun updateRule(rule: RouteRule) {
        updateSettings { s -> s.copy(rules = s.rules.map { if (it.id == rule.id) rule else it }) }
    }

    fun removeRule(id: String) {
        updateSettings { s -> s.copy(rules = s.rules.filterNot { it.id == id }) }
    }

    fun clearRules() {
        updateSettings { it.copy(rules = emptyList()) }
    }

    fun moveRule(id: String, delta: Int) {
        updateSettings { s ->
            val list = s.rules.toMutableList()
            val index = list.indexOfFirst { it.id == id }
            val target = index + delta
            if (index < 0 || target < 0 || target >= list.size) return@updateSettings s
            val item = list.removeAt(index)
            list.add(target, item)
            s.copy(rules = list)
        }
    }

    // ----------------------------------------------------------------------- DNS

    fun updateDns(transform: (DnsSettings) -> DnsSettings) {
        updateSettings { it.copy(dns = transform(it.dns)) }
    }

    fun addOrUpdateDnsServer(server: DnsServer) {
        updateDns { dns ->
            val exists = dns.servers.any { it.tag == server.tag }
            dns.copy(
                servers = if (exists) dns.servers.map { if (it.tag == server.tag) server else it }
                else dns.servers + server,
            )
        }
    }

    fun removeDnsServer(tag: String) {
        updateDns { dns ->
            val remaining = dns.servers.filterNot { it.tag == tag }
            val final = if (dns.final == tag) (remaining.firstOrNull()?.tag ?: "") else dns.final
            dns.copy(
                servers = remaining,
                final = final,
                rules = dns.rules.filterNot { it.server == tag },
            )
        }
    }

    fun addDnsRule(rule: DnsRule) {
        updateDns { it.copy(rules = it.rules + rule) }
    }

    fun removeDnsRule(id: String) {
        updateDns { dns -> dns.copy(rules = dns.rules.filterNot { it.id == id }) }
    }

    // ------------------------------------------------------------------------ AI

    fun updateAi(transform: (AiSettings) -> AiSettings) {
        update { data -> data.copy(ai = transform(data.ai)) }
    }

    // ------------------------------------------------------------------ self-made features (creative mode)

    fun upsertFeature(feature: NovaFeature, label: String? = "AI: 自造功能") {
        update(label) { data ->
            val exists = data.features.any { it.id == feature.id }
            data.copy(features = if (exists) data.features.map { if (it.id == feature.id) feature else it } else data.features + feature)
        }
    }

    fun deleteFeature(id: String, label: String? = "AI: 删除自造功能") {
        update(label) { data -> data.copy(features = data.features.filterNot { it.id == id }) }
    }

    fun markFeatureRun(id: String) {
        update { data ->
            data.copy(
                features = data.features.map {
                    if (it.id == id) it.copy(runCount = it.runCount + 1, lastRunAt = System.currentTimeMillis()) else it
                },
            )
        }
    }

    // ------------------------------------------------------------------ self-made plugins (real code runtime)

    fun upsertPlugin(plugin: NovaPlugin, label: String? = "AI: 自造插件") {
        update(label) { data ->
            val exists = data.plugins.any { it.id == plugin.id }
            data.copy(plugins = if (exists) data.plugins.map { if (it.id == plugin.id) plugin else it } else data.plugins + plugin)
        }
    }

    fun deletePlugin(id: String, label: String? = "AI: 删除插件") {
        update(label) { data -> data.copy(plugins = data.plugins.filterNot { it.id == id }) }
    }

    /** Marks an opened plugin as run (no undo snapshot, no engine reload). */
    fun markPluginRun(id: String) {
        update { data ->
            data.copy(plugins = data.plugins.map {
                if (it.id == id) it.copy(runCount = it.runCount + 1, lastRunAt = System.currentTimeMillis()) else it
            })
        }
    }

    /** Circuit breaker: disable a faulty plugin and remember why, without taking an undo snapshot. */
    fun markPluginError(id: String, error: String) {
        update { data ->
            data.copy(plugins = data.plugins.map {
                if (it.id == id) it.copy(enabled = false, lastError = error.trim().take(300), updatedAt = System.currentTimeMillis()) else it
            })
        }
    }

    fun setPluginEnabled(id: String, enabled: Boolean) {
        update { data ->
            data.copy(plugins = data.plugins.map {
                if (it.id == id) it.copy(enabled = enabled, lastError = if (enabled) null else it.lastError, updatedAt = System.currentTimeMillis()) else it
            })
        }
    }

    fun upsertProvider(provider: AiProvider) {
        updateAi { ai ->
            val exists = ai.providers.any { it.id == provider.id }
            ai.copy(providers = if (exists) ai.providers.map { if (it.id == provider.id) provider else it } else ai.providers + provider)
        }
    }

    fun removeProvider(id: String) {
        updateAi { ai ->
            val remaining = ai.providers.filterNot { it.id == id }
            ai.copy(
                providers = remaining,
                activeId = if (ai.activeId == id) (remaining.firstOrNull()?.id ?: "") else ai.activeId,
            )
        }
    }

    fun setActiveProvider(id: String) {
        updateAi { ai -> if (ai.providers.any { it.id == id }) ai.copy(activeId = id) else ai }
    }

    private fun updateActiveSession(transform: (List<ChatMessage>) -> List<ChatMessage>, titleFrom: ChatMessage? = null) {
        synchronized(lock) {
            val activeId = _activeSessionId.value
            val now = System.currentTimeMillis()
            val nextSessions = _sessions.value.map { session ->
                if (session.id != activeId) session else {
                    val messages = transform(session.messages).takeLast(MAX_CHAT_MESSAGES)
                    var title = session.title
                    if (titleFrom != null && titleFrom.role == "user" && (title.isBlank() || title == "新对话")) {
                        title = titleFrom.content.trim().replace('\n', ' ').take(24).ifBlank { "新对话" }
                    }
                    session.copy(messages = messages, title = title, updatedAt = now)
                }
            }
            _sessions.value = nextSessions
            _chat.value = nextSessions.firstOrNull { it.id == activeId }?.messages.orEmpty()
            persistSessions(nextSessions, activeId)
        }
    }

    fun appendChat(message: ChatMessage) {
        updateActiveSession({ it + message }, titleFrom = message)
    }

    fun updateChat(transform: (List<ChatMessage>) -> List<ChatMessage>) {
        updateActiveSession(transform)
    }

    /** Empties the current conversation without deleting it. */
    fun clearChat() {
        synchronized(lock) {
            val activeId = _activeSessionId.value
            val now = System.currentTimeMillis()
            val nextSessions = _sessions.value.map { session ->
                if (session.id == activeId) session.copy(messages = emptyList(), title = "新对话", updatedAt = now) else session
            }
            _sessions.value = nextSessions
            _chat.value = emptyList()
            persistSessions(nextSessions, activeId)
        }
    }

    /** Starts a fresh conversation while keeping every previous conversation readable. */
    fun newSession(): ChatSession {
        synchronized(lock) {
            val active = _sessions.value.firstOrNull { it.id == _activeSessionId.value }
            if (active != null && active.messages.isEmpty()) return active
            val session = ChatSession()
            val nextSessions = listOf(session) + _sessions.value
            _sessions.value = nextSessions
            _activeSessionId.value = session.id
            _chat.value = emptyList()
            persistSessions(nextSessions, session.id)
            return session
        }
    }

    fun switchSession(id: String) {
        synchronized(lock) {
            val target = _sessions.value.firstOrNull { it.id == id } ?: return
            _activeSessionId.value = target.id
            _chat.value = target.messages
            persistSessions(_sessions.value, target.id)
        }
    }

    /** Deletes a conversation. If it was the last one, it is reset to a fresh empty conversation. */
    fun deleteSession(id: String) {
        synchronized(lock) {
            val remaining = _sessions.value.filterNot { it.id == id }
            if (remaining.isEmpty()) {
                val fresh = ChatSession()
                _sessions.value = listOf(fresh)
                _activeSessionId.value = fresh.id
                _chat.value = emptyList()
                persistSessions(listOf(fresh), fresh.id)
                return
            }
            val activeId = if (_activeSessionId.value == id) {
                remaining.maxByOrNull { it.updatedAt }?.id ?: remaining.first().id
            } else _activeSessionId.value
            val messages = remaining.firstOrNull { it.id == activeId }?.messages.orEmpty()
            _sessions.value = remaining
            _activeSessionId.value = activeId
            _chat.value = messages
            persistSessions(remaining, activeId)
        }
    }

    fun rawJson(): String = json.encodeToString(_data.value)

    companion object {
        private const val KEY_DATA = "data_v1"
        private const val KEY_CHAT = "chat_v1"
        private const val KEY_SNAPSHOTS = "snapshots_v1"
        private const val KEY_BASELINE = "ai_baseline_v1"
        private const val KEY_SESSIONS = "ai_sessions_v1"
        private const val KEY_ACTIVE_SESSION = "ai_active_session_v1"
        private const val MAX_SNAPSHOTS = 8
        private const val MAX_CHAT_MESSAGES = 160
    }
}

private data class InitialChat(
    val sessions: List<ChatSession>,
    val activeId: String,
    val messages: List<ChatMessage>,
)
