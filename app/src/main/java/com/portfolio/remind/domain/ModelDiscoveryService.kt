package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.DiscoveredModel
import com.portfolio.remind.model.VoiceTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLEncoder

data class ModelDiscoveryResult(
    val voiceModels: List<DiscoveredModel>,
    val rewriteModels: List<DiscoveredModel>,
    val allModels: List<DiscoveredModel>,
)

object ModelClassifier {

    private val TRANSCRIBE_KEYWORDS = listOf(
        "transcribe",
        "whisper",
        "voxtral",
        "stt",
        "speech-to-text",
        "nova-",
        "distil-whisper",
        "sensevoice",
        "parakeet",
        "canary",
    )

    private val FAST_GEMINI_REWRITE_KEYWORDS = listOf(
        "helium",
        "hydrogen",
        "flash",
    )

    private val FAST_OPENAI_REWRITE_KEYWORDS = listOf(
        "helium",
        "hydrogen",
        "flash",
        "mini",
        "lite",
        "instant",
        "haiku",
        "small",
        "fast",
        "llama-3.3",
        "versatile",
    )

    private val NON_VOICE_EXCLUSIONS = listOf(
        "tts",
        "text-to-speech",
        "lyria",
        "music",
        "imagen",
        "veo",
        "embedding",
        "embed-",
        "moderation",
        "dall-e",
        "rerank",
        "live-translate",
    )

    private val NON_REWRITE_EXCLUSIONS = listOf(
        "transcribe",
        "whisper",
        "tts",
        "text-to-speech",
        "lyria",
        "music",
        "imagen",
        "veo",
        "embedding",
        "embed-",
        "moderation",
        "dall-e",
        "rerank",
        "live-translate",
        "genie",
        "nano-banana",
        "-image",
        "omni",
        "decision",
        "audio-preview",
        "voxtral",
        "realtime",
    )

    fun isTranscribeVoiceModel(modelId: String, providerType: ApiProviderType): Boolean {
        val lower = modelId.removePrefix("models/").lowercase().trim()
        if (lower.isEmpty()) return false
        if (NON_VOICE_EXCLUSIONS.any { lower.contains(it) }) return false
        return when (providerType) {
            ApiProviderType.GEMINI -> lower.contains("transcribe")
            ApiProviderType.OPENAI_COMPATIBLE -> TRANSCRIBE_KEYWORDS.any { lower.contains(it) }
            ApiProviderType.ANTHROPIC -> false
            ApiProviderType.LOCAL_ON_DEVICE -> lower == ApiProviderProfile.LOCAL_VOICE_MODEL_ID
        }
    }

    fun isFastRewriteModel(modelId: String, providerType: ApiProviderType): Boolean {
        val lower = modelId.removePrefix("models/").lowercase().trim()
        if (lower.isEmpty()) return false
        if (NON_REWRITE_EXCLUSIONS.any { lower.contains(it) }) return false
        if (lower.contains("-live")) return false
        return when (providerType) {
            ApiProviderType.GEMINI -> FAST_GEMINI_REWRITE_KEYWORDS.any { lower.contains(it) }
            ApiProviderType.OPENAI_COMPATIBLE -> FAST_OPENAI_REWRITE_KEYWORDS.any { lower.contains(it) }
            ApiProviderType.ANTHROPIC -> lower.contains("claude")
            ApiProviderType.LOCAL_ON_DEVICE -> lower == ApiProviderProfile.LOCAL_REWRITE_MODEL_ID
        }
    }

    fun parseGeminiModelsJson(rawJson: String): Pair<List<DiscoveredModel>, String?> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("models")
        val nextPageToken = root.optString("nextPageToken", "").ifBlank { null }
        if (arr == null) return emptyList<DiscoveredModel>() to nextPageToken

        val list = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("name", "").removePrefix("models/").trim()
                if (id.isEmpty()) continue
                val displayName = item.optString("displayName", id).ifBlank { id }
                val methods = mutableListOf<String>()
                val methodsArr = item.optJSONArray("supportedGenerationMethods")
                if (methodsArr != null) {
                    for (j in 0 until methodsArr.length()) {
                        val m = methodsArr.optString(j)
                        if (m.isNotBlank()) methods.add(m)
                    }
                }
                val lower = id.lowercase()
                val supportsBidi = methods.any { it.equals("bidiGenerateContent", ignoreCase = true) }
                val supportsGenerate = methods.any { it.equals("generateContent", ignoreCase = true) }
                val isVoice = isTranscribeVoiceModel(id, ApiProviderType.GEMINI)
                val transport = when {
                    !isVoice -> null
                    supportsBidi || lower.contains("transcribe-live") || lower.contains("-live") ->
                        VoiceTransport.GEMINI_LIVE_WS
                    else -> VoiceTransport.GEMINI_AUDIO_REST
                }
                val isRewrite = supportsGenerate && isFastRewriteModel(id, ApiProviderType.GEMINI)
                add(
                    DiscoveredModel(
                        id = id,
                        displayName = displayName,
                        isVoiceCapable = isVoice,
                        isRewriteCapable = isRewrite,
                        voiceTransport = transport,
                        supportedMethods = methods,
                    ),
                )
            }
        }
        return list to nextPageToken
    }

    fun parseOpenAiModelsJson(rawJson: String): List<DiscoveredModel> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", item.optString("name", "")).trim()
                if (id.isEmpty()) continue
                val isVoice = isTranscribeVoiceModel(id, ApiProviderType.OPENAI_COMPATIBLE)
                val transport = if (isVoice) VoiceTransport.OPENAI_AUDIO_REST else null
                val isRewrite = isFastRewriteModel(id, ApiProviderType.OPENAI_COMPATIBLE)
                add(
                    DiscoveredModel(
                        id = id,
                        displayName = id,
                        isVoiceCapable = isVoice,
                        isRewriteCapable = isRewrite,
                        voiceTransport = transport,
                    ),
                )
            }
        }
    }

    fun parseAnthropicModelsJson(rawJson: String): List<DiscoveredModel> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim()
                if (id.isEmpty()) continue
                val display = item.optString("display_name", id).ifBlank { id }
                add(
                    DiscoveredModel(
                        id = id,
                        displayName = display,
                        isVoiceCapable = false,
                        isRewriteCapable = true,
                        voiceTransport = null,
                    ),
                )
            }
        }
    }

    fun buildDiscoveryResult(allModels: List<DiscoveredModel>): ModelDiscoveryResult {
        val unique = allModels.distinctBy { it.id }
        val voice = unique
            .filter { it.isVoiceCapable }
            .sortedWith(compareBy<DiscoveredModel> { voicePriorityRank(it) }.thenBy { it.id })
        val fastRewrite = unique.filter { it.isRewriteCapable }
        val rewrite = (if (fastRewrite.isNotEmpty()) {
            fastRewrite
        } else {
            unique.filter { m ->
                val lower = m.id.lowercase()
                !m.isVoiceCapable && NON_REWRITE_EXCLUSIONS.none { lower.contains(it) } && !lower.contains("-live")
            }
        }).sortedWith(compareBy<DiscoveredModel> { rewritePriorityRank(it) }.thenBy { it.id })
        return ModelDiscoveryResult(
            voiceModels = voice,
            rewriteModels = rewrite,
            allModels = unique.sortedBy { it.id },
        )
    }

    private fun voicePriorityRank(model: DiscoveredModel): Int {
        val lower = model.id.lowercase()
        return when {
            lower == ApiProviderProfile.DEFAULT_VOICE_MODEL_ID -> 0
            lower.contains("transcribe-live") -> 1
            lower.contains("gpt-4o-transcribe") || lower.contains("gpt-4o-mini-transcribe") -> 2
            lower.contains("whisper-large-v3-turbo") -> 3
            lower.contains("transcribe") -> 4
            lower.contains("whisper") -> 5
            lower.contains("voxtral") -> 6
            else -> 10
        }
    }

    private fun rewritePriorityRank(model: DiscoveredModel): Int {
        val lower = model.id.lowercase()
        return when {
            lower == ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID -> 0
            lower == "gemini-helium" -> 1
            lower == "gemini-4-hydrogen" -> 2
            lower.contains("flash-lite") -> 3
            lower.contains("gemini-3.8-flash") -> 4
            lower.contains("flash") -> 5
            lower.contains("gpt-4.1-mini") || lower.contains("gpt-4o-mini") -> 6
            lower.contains("llama-3.1-8b-instant") || lower.contains("llama-3.3") -> 7
            lower.contains("mini") || lower.contains("lite") || lower.contains("haiku") || lower.contains("small") -> 8
            else -> 15
        }
    }
}

object ModelDropdownHelper {
    fun buildVoiceModels(provider: ApiProviderProfile, defaultModelId: String): List<DiscoveredModel> {
        val pool = (provider.voiceModels + provider.allModels).distinctBy { it.id }
        val filtered = pool.filter { ModelClassifier.isTranscribeVoiceModel(it.id, provider.type) }
        return pinDefaultFirst(filtered, defaultModelId)
    }

    fun buildRewriteModels(provider: ApiProviderProfile, defaultModelId: String): List<DiscoveredModel> {
        val pool = (provider.rewriteModels + provider.allModels).distinctBy { it.id }
        val strictFast = pool.filter { ModelClassifier.isFastRewriteModel(it.id, provider.type) }
        val selected = if (strictFast.isNotEmpty() || provider.type == ApiProviderType.GEMINI) {
            strictFast
        } else {
            provider.rewriteModels
        }
        return pinDefaultFirst(selected, defaultModelId)
    }

    fun pinDefaultFirst(models: List<DiscoveredModel>, defaultModelId: String): List<DiscoveredModel> {
        val unique = models.distinctBy { it.id }
        val cleanDefault = defaultModelId.trim()
        if (cleanDefault.isEmpty()) return unique
        val existing = unique.firstOrNull { it.id == cleanDefault }
        val defaultEntry = existing ?: DiscoveredModel(
            id = cleanDefault,
            displayName = cleanDefault,
            isVoiceCapable = true,
            isRewriteCapable = true,
            voiceTransport = if (cleanDefault.lowercase().contains("live")) {
                VoiceTransport.GEMINI_LIVE_WS
            } else {
                null
            },
        )
        return listOf(defaultEntry) + unique.filterNot { it.id == cleanDefault }
    }

    fun filterByKeyword(models: List<DiscoveredModel>, query: String): List<DiscoveredModel> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return models
        val tokens = needle.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return models.filter { m ->
            val hay = buildString {
                append(m.id.lowercase())
                append(' ')
                append(m.displayName.lowercase())
                m.voiceTransport?.badge?.let {
                    append(' ')
                    append(it.lowercase())
                }
            }
            tokens.all { hay.contains(it) }
        }
    }
}

class ModelDiscoveryService(private val client: OkHttpClient) {

    suspend fun discoverModels(
        profile: ApiProviderProfile,
        apiKey: String,
    ): Result<ModelDiscoveryResult> = withContext(Dispatchers.IO) {
        if (profile.type == ApiProviderType.LOCAL_ON_DEVICE) {
            val local = ApiProviderProfile.defaultLocalProfile()
            return@withContext Result.success(
                ModelDiscoveryResult(
                    voiceModels = local.voiceModels,
                    rewriteModels = local.rewriteModels,
                    allModels = local.voiceModels + local.rewriteModels,
                ),
            )
        }
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        if (!CloudVoicePipeline.isSafeHeaderValue(trimmedKey)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid characters in API key"))
        }
        val base = runCatching { CloudVoicePipeline.validateHttpsBaseUrl(profile.normalizedBaseUrl()) }
            .getOrElse { return@withContext Result.failure(IllegalArgumentException("HTTPS base URL required")) }

        runCatching {
            val discovered = when (profile.type) {
                ApiProviderType.GEMINI -> fetchGeminiModels(base, trimmedKey)
                ApiProviderType.ANTHROPIC -> fetchAnthropicModels(base, trimmedKey)
                ApiProviderType.OPENAI_COMPATIBLE -> fetchOpenAiModels(base, trimmedKey)
                ApiProviderType.LOCAL_ON_DEVICE -> emptyList()
            }
            ModelClassifier.buildDiscoveryResult(discovered)
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { err ->
                Result.failure(IllegalStateException(sanitizeDiscoveryError(err)))
            },
        )
    }

    private fun fetchGeminiModels(baseUrl: String, apiKey: String): List<DiscoveredModel> {
        val out = mutableListOf<DiscoveredModel>()
        var pageToken: String? = null
        var pages = 0
        do {
            val urlBuilder = StringBuilder("$baseUrl/v1beta/models?pageSize=100")
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
            }
            val request = Request.Builder()
                .url(urlBuilder.toString())
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                val body = readBoundedBody(response.body?.byteStream())
                val (items, next) = ModelClassifier.parseGeminiModelsJson(body)
                out.addAll(items)
                pageToken = next
            }
            pages++
        } while (!pageToken.isNullOrBlank() && pages < 5)
        return out
    }

    private fun fetchAnthropicModels(baseUrl: String, apiKey: String): List<DiscoveredModel> {
        val url = if (baseUrl.endsWith("/v1/models")) baseUrl else "$baseUrl/v1/models"
        val request = Request.Builder()
            .url(url)
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = readBoundedBody(response.body?.byteStream())
            return ModelClassifier.parseAnthropicModelsJson(body)
        }
    }

    private fun fetchOpenAiModels(baseUrl: String, apiKey: String): List<DiscoveredModel> {
        val url = if (baseUrl.endsWith("/models")) baseUrl else "$baseUrl/models"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = readBoundedBody(response.body?.byteStream())
            return ModelClassifier.parseOpenAiModelsJson(body)
        }
    }

    private fun readBoundedBody(stream: InputStream?): String {
        if (stream == null) return ""
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_RESPONSE_BYTES) {
                    throw IllegalStateException("Response too large")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toString("UTF-8")
    }

    internal fun sanitizeDiscoveryError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403") -> "Authentication failed (${msg.take(8)}). Check API key."
            msg.startsWith("HTTP 404") -> "Models endpoint not found (HTTP 404). Check Base URL."
            msg.startsWith("HTTP 429") -> "Rate limited (HTTP 429). Try again shortly."
            msg.startsWith("HTTP ") -> "API returned ${msg.take(8)}."
            msg == "Response too large" -> "Response exceeded safety size limit."
            else -> "Fetch failed (${t::class.simpleName ?: "NetworkError"})."
        }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
    }
}
