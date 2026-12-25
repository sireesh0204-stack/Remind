package com.portfolio.remind.model

import org.json.JSONArray
import org.json.JSONObject

enum class ApiProviderType(val label: String) {
    GEMINI("Google AI Studio (Gemini)"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API"),
    ANTHROPIC("Anthropic Claude"),
    LOCAL_ON_DEVICE("Local (On-Device)"),
}

enum class VoiceTransport(val badge: String) {
    GEMINI_LIVE_WS("Live WS"),
    OPENAI_AUDIO_REST("Audio REST"),
    GEMINI_AUDIO_REST("Gemini REST"),
    LOCAL_ON_DEVICE("On-Device"),
}

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val isVoiceCapable: Boolean,
    val isRewriteCapable: Boolean,
    val voiceTransport: VoiceTransport?,
    val supportedMethods: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("displayName", displayName)
        put("isVoiceCapable", isVoiceCapable)
        put("isRewriteCapable", isRewriteCapable)
        if (voiceTransport != null) put("voiceTransport", voiceTransport.name)
        put("supportedMethods", JSONArray(supportedMethods))
    }

    companion object {
        fun fromJson(obj: JSONObject): DiscoveredModel {
            val methods = mutableListOf<String>()
            val arr = obj.optJSONArray("supportedMethods")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i)
                    if (m.isNotBlank()) methods.add(m)
                }
            }
            val transportName = obj.optString("voiceTransport", "")
            val transport = runCatching { VoiceTransport.valueOf(transportName) }.getOrNull()
            return DiscoveredModel(
                id = obj.optString("id"),
                displayName = obj.optString("displayName", obj.optString("id")),
                isVoiceCapable = obj.optBoolean("isVoiceCapable", false),
                isRewriteCapable = obj.optBoolean("isRewriteCapable", false),
                voiceTransport = transport,
                supportedMethods = methods,
            )
        }
    }
}

data class ApiProviderProfile(
    val id: String,
    val name: String,
    val type: ApiProviderType,
    val baseUrl: String,
    val voiceModels: List<DiscoveredModel> = emptyList(),
    val rewriteModels: List<DiscoveredModel> = emptyList(),
    val allModels: List<DiscoveredModel> = emptyList(),
    val lastFetchedEpochMs: Long = 0L,
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("baseUrl", baseUrl)
        put("voiceModels", JSONArray(voiceModels.map { it.toJson() }))
        put("rewriteModels", JSONArray(rewriteModels.map { it.toJson() }))
        put("allModels", JSONArray(allModels.map { it.toJson() }))
        put("lastFetchedEpochMs", lastFetchedEpochMs)
    }

    companion object {
        const val DEFAULT_GEMINI_ID = "google_ai_studio"
        const val DEFAULT_OPENAI_ID = "openai"
        const val DEFAULT_GROQ_ID = "groq"
        const val DEFAULT_MISTRAL_ID = "mistral"
        const val DEFAULT_NVIDIA_ID = "nvidia"
        const val DEFAULT_ANTHROPIC_ID = "anthropic"
        const val DEFAULT_OPENROUTER_ID = "openrouter"
        const val LOCAL_PROVIDER_ID = "local_on_device"

        const val DEFAULT_VOICE_MODEL_ID = "gemini-transcribe-live-1"
        const val DEFAULT_REWRITE_MODEL_ID = "gemini-3.5-flash-lite"

        const val LOCAL_VOICE_MODEL_ID = "android-on-device-live"
        const val LOCAL_REWRITE_MODEL_ID = "local-rule-rephraser"

        fun isBuiltInId(id: String): Boolean = id in setOf(
            DEFAULT_GEMINI_ID,
            DEFAULT_OPENAI_ID,
            DEFAULT_GROQ_ID,
            DEFAULT_MISTRAL_ID,
            DEFAULT_NVIDIA_ID,
            DEFAULT_ANTHROPIC_ID,
            DEFAULT_OPENROUTER_ID,
            LOCAL_PROVIDER_ID,
        )

        fun defaultBuiltInProviders(): List<ApiProviderProfile> = listOf(
            defaultGeminiProfile(),
            defaultOpenAiProfile(),
            defaultGroqProfile(),
            defaultMistralProfile(),
            defaultNvidiaProfile(),
            defaultAnthropicProfile(),
            defaultOpenRouterProfile(),
            defaultLocalProfile(),
        )

        fun defaultGeminiProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_GEMINI_ID,
            name = "Google AI Studio",
            type = ApiProviderType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com",
            voiceModels = listOf(
                DiscoveredModel(
                    id = DEFAULT_VOICE_MODEL_ID,
                    displayName = "Gemini Transcribe Live 1",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-3.5-transcribe-live",
                    displayName = "Gemini 3.5 Transcribe Live",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-transcribe-1",
                    displayName = "Gemini Transcribe 1",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
            ),
            rewriteModels = listOf(
                DiscoveredModel(
                    id = DEFAULT_REWRITE_MODEL_ID,
                    displayName = "Gemini 3.5 Flash-Lite",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-helium",
                    displayName = "Gemini Helium",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-4-hydrogen",
                    displayName = "Gemini 4 Hydrogen",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-3.8-flash",
                    displayName = "Gemini 3.8 Flash",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-3.6-flash",
                    displayName = "Gemini 3.6 Flash",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
                DiscoveredModel(
                    id = "gemini-3.1-flash-lite",
                    displayName = "Gemini 3.1 Flash-Lite",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent"),
                ),
            ),
        )

        fun defaultOpenAiProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_OPENAI_ID,
            name = "OpenAI",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.openai.com/v1",
            voiceModels = listOf(
                DiscoveredModel("gpt-4o-transcribe", "GPT-4o Transcribe", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("gpt-4o-mini-transcribe", "GPT-4o Mini Transcribe", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("whisper-1", "Whisper 1", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = listOf(
                DiscoveredModel("gpt-4.1-mini", "GPT-4.1 Mini", false, true, null),
                DiscoveredModel("gpt-4.1-nano", "GPT-4.1 Nano", false, true, null),
                DiscoveredModel("gpt-4o-mini", "GPT-4o Mini", false, true, null),
            ),
        )

        fun defaultGroqProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_GROQ_ID,
            name = "Groq",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.groq.com/openai/v1",
            voiceModels = listOf(
                DiscoveredModel("whisper-large-v3-turbo", "Whisper Large v3 Turbo", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("whisper-large-v3", "Whisper Large v3", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = listOf(
                DiscoveredModel("llama-3.3-70b-versatile", "Llama 3.3 70B Versatile", false, true, null),
                DiscoveredModel("llama-3.1-8b-instant", "Llama 3.1 8B Instant", false, true, null),
            ),
        )

        fun defaultMistralProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_MISTRAL_ID,
            name = "Mistral",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.mistral.ai/v1",
            voiceModels = listOf(
                DiscoveredModel("voxtral-mini-latest", "Voxtral Mini", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = listOf(
                DiscoveredModel("mistral-small-latest", "Mistral Small", false, true, null),
                DiscoveredModel("ministral-8b-latest", "Ministral 8B", false, true, null),
            ),
        )

        fun defaultNvidiaProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_NVIDIA_ID,
            name = "NVIDIA NIM",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://integrate.api.nvidia.com/v1",
            voiceModels = listOf(
                DiscoveredModel("nvidia/parakeet-ctc-1.1b-asr", "Parakeet CTC 1.1B ASR", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("openai/whisper-large-v3", "Whisper Large v3 (NIM)", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = listOf(
                DiscoveredModel("meta/llama-3.3-70b-instruct", "Llama 3.3 70B (NIM)", false, true, null),
                DiscoveredModel("mistralai/mistral-small-24b-instruct", "Mistral Small 24B (NIM)", false, true, null),
            ),
        )

        fun defaultAnthropicProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_ANTHROPIC_ID,
            name = "Anthropic",
            type = ApiProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com",
            voiceModels = emptyList(),
            rewriteModels = listOf(
                DiscoveredModel("claude-haiku-4-5", "Claude Haiku 4.5", false, true, null),
                DiscoveredModel("claude-sonnet-4-6", "Claude Sonnet 4.6", false, true, null),
                DiscoveredModel("claude-3-5-haiku-latest", "Claude 3.5 Haiku", false, true, null),
            ),
        )

        fun defaultOpenRouterProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_OPENROUTER_ID,
            name = "OpenRouter",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://openrouter.ai/api/v1",
            voiceModels = emptyList(),
            rewriteModels = listOf(
                DiscoveredModel("google/gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", false, true, null),
                DiscoveredModel("openai/gpt-4o-mini", "GPT-4o Mini", false, true, null),
                DiscoveredModel("anthropic/claude-3.5-haiku", "Claude 3.5 Haiku", false, true, null),
            ),
        )

        fun defaultLocalProfile(): ApiProviderProfile = ApiProviderProfile(
            id = LOCAL_PROVIDER_ID,
            name = "Local (On-Device)",
            type = ApiProviderType.LOCAL_ON_DEVICE,
            baseUrl = "local://on-device",
            voiceModels = listOf(
                DiscoveredModel(
                    id = LOCAL_VOICE_MODEL_ID,
                    displayName = "Android On-Device Live",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.LOCAL_ON_DEVICE,
                    supportedMethods = listOf("local"),
                ),
            ),
            rewriteModels = listOf(
                DiscoveredModel(
                    id = LOCAL_REWRITE_MODEL_ID,
                    displayName = "Local Rule Rephraser (< 5ms)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = null,
                    supportedMethods = listOf("local"),
                ),
            ),
        )

        fun fromJson(obj: JSONObject): ApiProviderProfile {
            fun parseList(key: String): List<DiscoveredModel> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(DiscoveredModel.fromJson(it)) }
                    }
                }
            }
            val type = runCatching {
                ApiProviderType.valueOf(obj.optString("type", ApiProviderType.GEMINI.name))
            }.getOrDefault(ApiProviderType.GEMINI)

            return ApiProviderProfile(
                id = obj.optString("id"),
                name = obj.optString("name"),
                type = type,
                baseUrl = obj.optString("baseUrl"),
                voiceModels = parseList("voiceModels"),
                rewriteModels = parseList("rewriteModels"),
                allModels = parseList("allModels"),
                lastFetchedEpochMs = obj.optLong("lastFetchedEpochMs", 0L),
            )
        }
    }
}
