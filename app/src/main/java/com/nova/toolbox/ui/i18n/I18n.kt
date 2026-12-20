package com.nova.toolbox.ui.i18n

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class NovaLanguage(val code: String, val nativeName: String, val englishName: String, val rtl: Boolean = false)

/**
 * Lightweight runtime localization for Nova's Compose UI.
 *
 * Most Nova UI strings are Chinese literals passed to `Text(...)`. All UI files import our
 * drop-in Text wrapper (ui/i18n/NovaText.kt), which asks this object to translate the exact
 * literal for the selected app language. Translations live in assets/i18n/<code>.json; when a
 * string is missing (e.g. a dynamically assembled runtime message) the original Chinese text is
 * shown as a safe fallback. Language choice is persisted in AppSettings.language.
 */
object I18n {
    val languages: List<NovaLanguage> = listOf(
        NovaLanguage("en", "English", "English"),
        NovaLanguage("fr", "Français", "French"),
        NovaLanguage("zh-CN", "简体中文", "Simplified Chinese"),
        NovaLanguage("zh-TW", "繁體中文", "Traditional Chinese"),
        NovaLanguage("ja", "日本語", "Japanese"),
        NovaLanguage("ko", "한국어", "Korean"),
        NovaLanguage("ru", "Русский", "Russian"),
        NovaLanguage("fa", "فارسی", "Persian", rtl = true),
        NovaLanguage("ar", "العربية", "Arabic", rtl = true),
        NovaLanguage("es", "Español", "Spanish"),
    )

    val codes: Set<String> = languages.map { it.code }.toSet()

    /** Compose observable: reading this in a composable subscribes it to language changes. */
    var language by mutableStateOf("zh-CN")
        private set

    @Volatile
    private var appContext: Context? = null

    private val maps = ConcurrentHashMap<String, Map<String, String>>()

    fun init(context: Context) {
        appContext = context.applicationContext
        // Preload every non-default language map off the main thread so switching is instant.
        Thread({
            for (lang in languages) {
                if (lang.code != "zh-CN") runCatching { load(lang.code) }
            }
        }, "NovaI18nPreload").apply { isDaemon = true; start() }
    }

    private fun load(code: String): Map<String, String> {
        maps[code]?.let { return it }
        val ctx = appContext ?: return emptyMap()
        val raw = runCatching {
            ctx.assets.open("i18n/$code.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return emptyMap()
        val parsed = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyMap()
        val map = HashMap<String, String>(parsed.size)
        for ((key, value) in parsed) {
            val translated = runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()
            if (!translated.isNullOrEmpty()) map[key] = translated
        }
        maps[code] = map
        return map
    }

    fun applyLanguage(rawCode: String) {
        val code = if (rawCode in codes) rawCode else "zh-CN"
        if (code != "zh-CN") runCatching { load(code) }
        runCatching { Locale.setDefault(Locale.forLanguageTag(code)) }
        if (language != code) language = code
    }

    fun tr(text: String, lang: String = language): String {
        if (lang == "zh-CN" || text.isBlank()) return text
        val map = maps[lang] ?: if (appContext != null) runCatching { load(lang) }.getOrDefault(emptyMap()) else emptyMap()
        map[text]?.let { return it }
        // Composite runtime labels such as "Nova VPN · 未连接" or "节点名 · VLESS · 直连模式":
        // translate the segments that are known UI labels and leave user data (node names) untouched.
        if (text.contains(" · ")) {
            val parts = text.split(" · ")
            var any = false
            val mapped = parts.map { part ->
                val hit = map[part]
                if (hit != null) { any = true; hit } else part
            }
            if (any) return mapped.joinToString(" · ")
        }
        return text
    }

    fun isRtl(code: String): Boolean = languages.any { it.code == code && it.rtl }

    fun nativeName(code: String): String = languages.firstOrNull { it.code == code }?.nativeName ?: "简体中文"
}
