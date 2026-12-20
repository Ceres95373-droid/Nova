package com.nova.toolbox.data

/**
 * Curated catalog of chat models exposed by the built-in providers.
 *
 * Refreshed 2026-12-17 (China time) from provider docs / release notes and public model
 * trackers. Model line-ups change every few weeks: anything missing here can still be typed
 * manually in the provider editor, and the model picker always keeps the currently selected
 * model of each provider in its list.
 */
val MODEL_CATALOG: Map<String, List<String>> = mapOf(
    // DeepSeek: deepseek-flash now serves DeepSeek-V4.1-Flash-1214 (updated 2026-12-14);
    // deepseek-v4-pro serves DeepSeek-V4-Pro-0813. Old names remain accepted aliases.
    "deepseek" to listOf(
        "deepseek-flash", "deepseek-v4-pro", "deepseek-v4-flash", "deepseek-chat", "deepseek-reasoner",
    ),
    // OpenAI: GPT-6.3 Astra (2026-12-11), GPT-6.2 Sol/Astra (2026-11-17), GPT-6.1 Terra/Sol,
    // GPT-6 Cyber/Luna, then still-listable GPT-5.x / GPT-4.x / o-series.
    "openai" to listOf(
        "gpt-6.3-astra", "gpt-6.2-sol", "gpt-6.2-astra", "gpt-6.1-terra", "gpt-6.1-sol",
        "gpt-6-cyber", "gpt-6-luna", "gpt-5.6-sol", "gpt-5.6-terra", "gpt-5.6-luna",
        "gpt-5.5-pro", "gpt-5.4-pro", "gpt-5.4-mini", "gpt-5.4-nano", "gpt-5.3-codex",
        "gpt-5.2", "gpt-5.1", "gpt-5", "gpt-5-mini", "gpt-5-nano",
        "gpt-4.1", "gpt-4.1-mini", "gpt-4o", "gpt-4o-mini",
        "o3", "o3-pro", "o3-mini", "o4-mini", "o1",
    ),
    // Anthropic: Claude Fable 5.2 / Mythos 5.2 (2026-11-09), Opus/Sonnet/Haiku 5.5, plus 5.x / 4.x legacy.
    "anthropic" to listOf(
        "claude-fable-5-2", "claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5", "claude-mythos-5-2",
        "claude-fable-5-1", "claude-fable-5", "claude-opus-5", "claude-sonnet-5",
        "claude-opus-4-8", "claude-opus-4-7", "claude-opus-4-6",
        "claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-5", "claude-sonnet-4-0",
        "claude-3-7-sonnet-latest", "claude-3-5-sonnet-latest", "claude-3-5-haiku-latest",
    ),
    // Gemini: Gemini 4 Neon / Hydrogen / Carbon (Argon retired on 2026-12-15), then 3.8 Flash and older.
    "gemini" to listOf(
        "gemini-4-neon", "gemini-4-hydrogen", "gemini-4-carbon",
        "gemini-3.8-flash", "gemini-3.7-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-pro-preview",
        "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-2.0-flash-lite",
    ),
    // xAI: Grok 4.7 is the current flagship (code + chat, configurable reasoning); older 4.x still callable.
    "xai" to listOf(
        "grok-4.7", "grok-4.6", "grok-4.5", "grok-4.3",
        "grok-4.20-0309-reasoning", "grok-4.20-0309-non-reasoning", "grok-4.20-multi-agent-0309", "grok-4.20",
        "grok-build-latest", "grok-4", "grok-4-fast-reasoning", "grok-4-fast-non-reasoning",
        "grok-3", "grok-3-mini", "grok-code-fast-1",
    ),
    // Moonshot Kimi: K3.1 Pro (latest flagship) / Highspeed, K3, K2.7 code, K2.6 / K2.5, older K2 and moonshot-v1.
    "moonshot" to listOf(
        "kimi-k3.1-pro", "kimi-k3.1-pro-highspeed", "kimi-k3", "kimi-k2.7-code", "kimi-k2.7-code-highspeed",
        "kimi-k2.6", "kimi-k2.5", "kimi-k2-thinking", "kimi-k2-thinking-turbo", "kimi-k2-turbo-preview",
        "kimi-k2-0905-preview", "kimi-latest", "kimi-thinking-preview",
        "moonshot-v1-128k", "moonshot-v1-32k", "moonshot-v1-8k",
    ),
    // Alibaba Model Studio: Qwen4 Max is best performance, Qwen3.7 Plus default balance, Qwen3.8 Flash cost first.
    "qwen" to listOf(
        "qwen4-max", "qwen4-35b-a3b", "qwen3.8-max", "qwen3.8-flash", "qwen3.7-plus", "qwen3.7-max", "qwen3.7-flash",
        "qwen3.6-plus", "qwen3.6-flash", "qwen3.5-plus", "qwen3.5-flash", "qwen3.5-397b-a17b", "qwen3.5-122b-a10b",
        "qwen3-coder-flash", "qwen-plus", "qwen-max", "qwen-turbo",
        "qwen3-max", "qwen3-coder-plus", "qwen3-235b-a22b", "qwen3-32b", "qwq-plus",
    ),
    // Zhipu GLM: GLM-5.4 newest flagship, GLM-5.3 / 5.3-Flash, 5.2, 5.1, 5-Turbo, then GLM-4.7 and older.
    "zhipu" to listOf(
        "glm-5.4", "glm-5.3", "glm-5.3-flash", "glm-5.2", "glm-5.1", "glm-5-turbo", "glm-5",
        "glm-4.7", "glm-4.7-flash", "glm-4.6", "glm-4.5", "glm-4.5-air", "glm-4.5-flash", "glm-z1-air",
    ),
    // MiniMax: M4 / M4-Highspeed (current frontier), M3.1-Flash, M3; M2.5/M2.7 were retired on 2026-11-18.
    "minimax" to listOf(
        "MiniMax-M4", "MiniMax-M4-Highspeed", "MiniMax-M3.1-Flash", "MiniMax-M3", "MiniMax-Text-01",
    ),
    // Doubao on Volcengine Ark: Seed 2.2 Turbo snapshot (2026-12-15), Seed 2.1 Pro/Turbo/Lite snapshots, older seeds.
    "doubao" to listOf(
        "doubao-seed-2-2-turbo-261215", "doubao-seed-2-1-pro-260915", "doubao-seed-2-1-turbo-260628",
        "doubao-seed-2-1-lite-260915", "doubao-seed-2-1-pro-260628",
        "doubao-seed-1-6", "doubao-seed-1-6-thinking", "doubao-1-5-pro-32k", "doubao-1-5-lite-32k",
    ),
    // Baidu Qianfan: ERNIE 5.5 Flash Preview (updated model list 2026-11-25), then ERNIE 4.5 / X1 family.
    "baidu" to listOf(
        "ernie-5.5-flash-preview", "ernie-4.5-turbo-128k", "ernie-4.5-turbo-32k", "ernie-4.5-8k-preview",
        "ernie-x1-turbo-32k", "ernie-4.0-turbo-8k",
    ),
    // Tencent Hunyuan: Hy4 / Hy4 Flash (Nov 2026, OpenAI-compatible at api.hunyuan.cloud.tencent.com/v1), Hy3, older.
    "hunyuan" to listOf(
        "hy4", "hy4-flash", "hy3", "hunyuan-turbos-latest", "hunyuan-t1-latest", "hunyuan-large", "hunyuan-standard",
    ),
    // iFlytek Spark (Astron token plan): Spark X2.5, X2 Flash, older Spark 4.0 Ultra / 3.5.
    "spark" to listOf(
        "spark-x2.5", "xsparkx2flash", "4.0Ultra", "generalv3.5", "max-32k", "pro-128k", "lite",
    ),
    // StepFun: Step 5 flagship (released 2026-11-30), then Step 3 / 2 / 1o.
    "stepfun" to listOf(
        "step-5", "step-3", "step-2-16k", "step-2-mini", "step-1o-turbo-vision", "step-1v-8k",
    ),
    "yi" to listOf("yi-lightning", "yi-large", "yi-medium", "yi-spark"),
    // SiliconFlow hosts DeepSeek V4.1 Flash (1214 / 1017 snapshots) plus older open models.
    "siliconflow" to listOf(
        "deepseek-ai/DeepSeek-V4.1-Flash-1214", "deepseek-ai/DeepSeek-V4.1-Flash-1017", "deepseek-ai/DeepSeek-V4.1-Flash",
        "deepseek-ai/DeepSeek-V3.2", "deepseek-ai/DeepSeek-R1", "deepseek-ai/DeepSeek-V3.1",
        "Qwen/Qwen3-235B-A22B-Instruct-2507", "Qwen/Qwen3-Coder-480B-A35B-Instruct",
        "moonshotai/Kimi-K2-Instruct", "zai-org/GLM-4.6",
    ),
    // OpenRouter aggregates labs; slugs can be adjusted in the provider editor if a route is renamed.
    "openrouter" to listOf(
        "openai/gpt-6.3-astra", "openai/gpt-6.2-sol", "openai/gpt-6-astra", "openai/gpt-5.2", "openai/gpt-4o-mini",
        "anthropic/claude-fable-5.2", "anthropic/claude-sonnet-5.5", "anthropic/claude-opus-5.5",
        "google/gemini-4-neon", "google/gemini-4-hydrogen", "google/gemini-4-carbon",
        "x-ai/grok-4.7", "deepseek/deepseek-flash", "deepseek/deepseek-v4-pro", "deepseek/deepseek-r1",
        "qwen/qwen4-max", "moonshotai/kimi-k3.1-pro", "z-ai/glm-5.4", "minimax/minimax-m4",
    ),
    "groq" to listOf(
        "openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.3-70b-versatile", "llama-3.1-8b-instant",
        "moonshotai/kimi-k2-instruct-0905", "moonshotai/kimi-k2-instruct", "qwen/qwen3-32b",
    ),
    // Mistral: Mistral Large 3 (mistral-large-2512), Medium 3.1 (mistral-medium-2508) and smaller models.
    "mistral" to listOf(
        "mistral-large-3", "mistral-large-2512", "mistral-medium-3.1", "mistral-medium-latest", "mistral-small-latest",
        "magistral-medium-latest", "magistral-small-latest", "codestral-latest", "pixtral-large-latest",
        "mistral-large-latest", "mistral-medium-latest", "mistral-small-latest",
    ).distinct(),
    "together" to listOf(
        "meta-llama/Llama-3.3-70B-Instruct-Turbo", "deepseek-ai/DeepSeek-R1", "deepseek-ai/DeepSeek-V3",
        "Qwen/Qwen2.5-72B-Instruct-Turbo", "Qwen/QwQ-32B", "mistralai/Mistral-Small-24B-Instruct-2501",
    ),
    // Fireworks serverless: DeepSeek V4.1 Flash is the current flagship hosted open model (ID verified in docs).
    "fireworks" to listOf(
        "accounts/fireworks/models/deepseek-v4p1-flash", "accounts/fireworks/models/deepseek-v3",
        "accounts/fireworks/models/deepseek-r1", "accounts/fireworks/models/llama-v3p3-70b-instruct",
        "accounts/fireworks/models/qwen3-235b-a22b", "accounts/fireworks/models/kimi-k2-instruct",
    ),
    "perplexity" to listOf("sonar", "sonar-pro", "sonar-reasoning", "sonar-reasoning-pro", "sonar-deep-research"),
    "nvidia" to listOf("deepseek-ai/deepseek-r1", "deepseek-ai/deepseek-v3.1", "meta/llama-3.3-70b-instruct", "qwen/qwen2.5-coder-32b-instruct", "openai/gpt-oss-120b"),
    "ollama" to listOf("qwen3", "deepseek-r1", "llama3.2", "llama3.3", "gemma3", "mistral", "phi4"),
    "lmstudio" to listOf("local-model", "qwen3", "deepseek-r1-distill-qwen", "gemma-3", "llama-3.2"),
    "custom" to emptyList(),
)

/**
 * Older default model ids shipped by Nova <= 1.3.0. During the December 2026 catalog upgrade
 * these are transparently replaced by the new defaults — but only when the stored value is
 * still exactly that old default (a deliberately chosen custom model is never overwritten).
 */
val LEGACY_DEFAULT_MODELS: Map<String, Pair<String, String>> = mapOf(
    "deepseek" to ("deepseek-chat" to "deepseek-flash"),
    "openai" to ("gpt-4o-mini" to "gpt-6.3-astra"),
    "anthropic" to ("claude-sonnet-4-5" to "claude-sonnet-5-5"),
    "gemini" to ("gemini-2.5-flash" to "gemini-4-neon"),
    "xai" to ("grok-4" to "grok-4.7"),
    "moonshot" to ("kimi-k2-0905-preview" to "kimi-k3.1-pro"),
    "qwen" to ("qwen3-max" to "qwen4-max"),
    "zhipu" to ("glm-4.6" to "glm-5.4"),
    "minimax" to ("MiniMax-M2" to "MiniMax-M4"),
    "doubao" to ("doubao-seed-1-6" to "doubao-seed-2-2-turbo-261215"),
    "baidu" to ("ernie-4.5-turbo-128k" to "ernie-5.5-flash-preview"),
    "hunyuan" to ("hunyuan-turbos-latest" to "hy4-flash"),
    "spark" to ("4.0Ultra" to "spark-x2.5"),
    "stepfun" to ("step-3" to "step-5"),
    "siliconflow" to ("deepseek-ai/DeepSeek-V3.2" to "deepseek-ai/DeepSeek-V4.1-Flash-1214"),
    "mistral" to ("mistral-large-latest" to "mistral-large-3"),
    "openrouter" to ("openai/gpt-4o-mini" to "openai/gpt-6.3-astra"),
    "fireworks" to ("accounts/fireworks/models/deepseek-v3" to "accounts/fireworks/models/deepseek-v4p1-flash"),
)

/** Ordered list for a provider: user order first, then catalog, then the currently selected model. */
fun modelListFor(provider: AiProvider, order: List<String> = emptyList()): List<String> {
    val base = MODEL_CATALOG[provider.id].orEmpty()
    val result = ArrayList<String>()
    for (m in order + base + listOf(provider.model)) {
        val clean = m.trim()
        if (clean.isNotEmpty() && clean !in result) result.add(clean)
    }
    return result
}

/** Older Claude models that take the extended-thinking `thinking.budget_tokens` parameter. */
fun supportsAnthropicThinking(model: String): Boolean = model.lowercase().let {
    it.contains("claude-3-7") || it.contains("claude-sonnet-4") || it.contains("claude-opus-4-0") ||
        it.contains("claude-opus-4-1") || it.contains("claude-sonnet-4-0") || it.contains("claude-opus-4-5") ||
        it.contains("claude-haiku-4-5") || it.contains("claude-4")
}

/** Newer Claude models (5.x / Fable / Mythos / Opus 4.6+) use adaptive thinking controlled by `output_config.effort`. */
fun supportsAnthropicAdaptiveEffort(model: String): Boolean = model.lowercase().let {
    it.contains("fable") || it.contains("mythos") || it.contains("opus-5") || it.contains("sonnet-5") ||
        it.contains("haiku-5") || it.contains("opus-4-6") || it.contains("opus-4-7") || it.contains("opus-4-8")
}

/** OpenAI reasoning-effort support heuristic for OpenAI-compatible endpoints. */
fun supportsOpenAiReasoningEffort(model: String): Boolean = model.lowercase().let {
    it.startsWith("o1") || it.startsWith("o3") || it.startsWith("o4") || it.startsWith("gpt-5") || it.startsWith("gpt-6") ||
        it.contains("gpt-oss") || it.contains("/gpt-5") || it.contains("/gpt-6") || it.contains("/o3") || it.contains("/o4")
}

/** GPT-5.x (newer) / GPT-6 accept reasoning_effort=none; o-series and older models only go down to low. */
fun openAiSupportsNoEffort(model: String): Boolean = model.lowercase().let {
    it.startsWith("gpt-6") || it.startsWith("gpt-5.1") || it.startsWith("gpt-5.2") || it.startsWith("gpt-5.3") ||
        it.startsWith("gpt-5.4") || it.startsWith("gpt-5.5") || it.startsWith("gpt-5.6") || it.contains("/gpt-6")
}

/** Gemini 3.x / 4.x use thinkingLevel (low/medium/high); Gemini 2.5 uses thinkingBudget. */
fun geminiUsesThinkingLevel(model: String): Boolean = model.lowercase().startsWith("gemini-3") || model.lowercase().startsWith("gemini-4")

val REASONING_LEVELS: List<Pair<String, String>> = listOf(
    "auto" to "自动",
    "off" to "关闭",
    "low" to "低",
    "medium" to "中",
    "high" to "高",
)

fun reasoningLevelLabel(level: String): String = REASONING_LEVELS.firstOrNull { it.first == level }?.second ?: "自动"

/** UDP-only proxy protocols cannot be probed by a TCP handshake. */
fun isUdpOnlyProtocol(type: String): Boolean = type.lowercase() in setOf("hysteria2", "hysteria", "tuic", "wireguard", "juicity")
