package com.portfolio.remind.domain

import android.util.Base64
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * BYOK cloud pipeline supporting Gemini, OpenAI/Groq/Mistral/NVIDIA/OpenRouter-compatible,
 * and Anthropic endpoints for audio transcription and clear-sentence rewriting.
 */
object CloudVoicePipeline {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_RESPONSE_BYTES = 512 * 1024

    private class HttpStatusException(val code: Int) : RuntimeException("HTTP $code")

    internal fun isSafeHeaderValue(value: String): Boolean =
        value.isNotEmpty() && value.all { it.code in 0x20..0x7E }

    internal fun validateHttpsBaseUrl(rawUrl: String): String {
        val cleaned = rawUrl.trim().trimEnd('/')
        val uri = runCatching { URI(cleaned) }.getOrNull()
            ?: throw IllegalArgumentException("HTTPS base URL required")
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("HTTPS base URL required")
        }
        if (uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
            throw IllegalArgumentException("HTTPS base URL must not include credentials, query, or fragment")
        }
        val host = uri.host.lowercase().trim('[', ']')
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host == "0.0.0.0" ||
            host == "::1" ||
            host == "0:0:0:0:0:0:0:1" ||
            host.startsWith("127.") ||
            host.startsWith("169.254.") ||
            host.contains("127.0.0.1") ||
            host.contains("169.254.169.254")
        ) {
            throw IllegalArgumentException("HTTPS base URL host is not allowed")
        }
        return cleaned
    }

    internal fun encodePathSegment(segment: String): String {
        return URLEncoder.encode(segment.trim(), "UTF-8").replace("+", "%20")
    }

    internal fun safeErrorSummary(t: Throwable): String = when (t) {
        is HttpStatusException -> "HTTP ${t.code}"
        is IllegalArgumentException -> "Invalid HTTPS URL"
        else -> t::class.simpleName ?: "NetworkError"
    }

    suspend fun transcribeAudio(
        wavBytes: ByteArray,
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey.trim()
            if (key.isEmpty()) error("API key is missing")
            if (!isSafeHeaderValue(key)) error("Invalid characters in API key")
            when (provider.type) {
                ApiProviderType.OPENAI_COMPATIBLE -> transcribeOpenAi(wavBytes, provider.normalizedBaseUrl(), modelId, key)
                ApiProviderType.GEMINI -> transcribeGemini(wavBytes, provider.normalizedBaseUrl(), modelId, key)
                ApiProviderType.ANTHROPIC -> error("Anthropic does not support audio transcription")
                ApiProviderType.LOCAL_ON_DEVICE -> error("Provider is Local (On-Device)")
            }
        }
    }

    suspend fun rewriteAndExtract(
        rawTranscript: String,
        nowMillis: Long,
        zoneId: ZoneId,
        provider: ApiProviderProfile?,
        apiKey: String,
        modelId: String,
        clearSentenceRewrite: Boolean,
        baseSource: CaptureSource = CaptureSource.HYBRID_STREAM_REWRITE,
    ): ParsedReminderResult = withContext(Dispatchers.IO) {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty() ||
            provider == null ||
            provider.type == ApiProviderType.LOCAL_ON_DEVICE ||
            apiKey.isBlank() ||
            modelId.isBlank() ||
            !clearSentenceRewrite
        ) {
            return@withContext LocalReminderRephraser.process(trimmed, nowMillis, zoneId)
        }

        val key = apiKey.trim()
        if (!isSafeHeaderValue(key)) {
            return@withContext LocalReminderRephraser.process(
                trimmed,
                nowMillis,
                zoneId,
                fallbackNote = "Offline fallback (Invalid API key)",
            )
        }
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val prompt = buildRewritePrompt(trimmed, now)

        val responseResult = runCatching {
            when (provider.type) {
                ApiProviderType.OPENAI_COMPATIBLE -> callOpenAiChat(provider.normalizedBaseUrl(), modelId, key, prompt)
                ApiProviderType.GEMINI -> callGeminiText(provider.normalizedBaseUrl(), modelId, key, prompt)
                ApiProviderType.ANTHROPIC -> callAnthropicMessages(provider.normalizedBaseUrl(), modelId, key, prompt)
                ApiProviderType.LOCAL_ON_DEVICE -> error("Offline")
            }
        }

        responseResult.fold(
            onSuccess = { modelText ->
                val parsed = extractReminderJson(
                    modelText = modelText,
                    rawTranscript = trimmed,
                    zoneId = zoneId,
                    source = baseSource,
                    nowMillis = nowMillis,
                )
                parsed ?: LocalReminderRephraser.process(
                    trimmed,
                    nowMillis,
                    zoneId,
                    fallbackNote = "Used local parser (unreadable model output)",
                )
            },
            onFailure = { err ->
                LocalReminderRephraser.process(
                    trimmed,
                    nowMillis,
                    zoneId,
                    fallbackNote = "Offline fallback (${safeErrorSummary(err)})",
                )
            },
        )
    }

    internal fun buildRewritePrompt(rawTranscript: String, now: ZonedDateTime): String {
        val isoNow = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
        return """
            Convert the spoken entry into one clear, short English sentence. Decide whether it is a plain note or a timed reminder.
            Current local date-time: $isoNow (${now.zone.id}, ${now.dayOfWeek}).
            Spoken entry: "$rawTranscript"
            Return ONLY valid JSON with these exact keys:
            {"clean_text":"<short clear sentence without redundant time, repeat, or 'this is a note' boilerplate>","is_note":<true or false>,"has_time":<true or false>,"trigger_iso":<YYYY-MM-DDTHH:MM or null>,"recurrence":{"type":"none|daily|every_n_days|weekly|monthly|yearly","interval":<int>=1>,"days_of_week":[<1=Mon..7=Sun>],"months_of_year":[<1=Jan..12=Dec>],"day_of_month":<1..31 or null>}}
            Rules:
            - Set is_note to true ONLY when the speaker explicitly says it is a note (e.g. "this is a note", "save as a note", "it is a note"). When is_note is true, set has_time to false, trigger_iso to null, and recurrence.type to "none".
            - Use "every_n_days" with interval=2 for alternate/alternative/every other day. Use "weekly" with days_of_week for weekdays (1..5), weekends (6,7), or selective days. Use "monthly" with months_of_year for selective months (e.g. Jan, Apr, Jul, Oct). Use "yearly" for annual dates.
            - Otherwise set is_note to false and recurrence.type to "none". If no date or time is mentioned, set has_time to false and trigger_iso to null.
        """.trimIndent()
    }

    internal fun parseOpenAiRewriteResponse(responseBody: String): String? {
        return runCatching {
            val root = JSONObject(responseBody)
            root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }.getOrNull()
    }

    internal fun parseGeminiRewriteResponse(responseBody: String): String? {
        return runCatching {
            val root = JSONObject(responseBody)
            val parts = root.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotBlank()) return@runCatching text
            }
            null
        }.getOrNull()
    }

    internal fun parseAnthropicRewriteResponse(responseBody: String): String? {
        return runCatching {
            val root = JSONObject(responseBody)
            val content = root.getJSONArray("content")
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i) ?: continue
                if (block.optString("type") != "text") continue
                val text = block.optString("text", "")
                if (text.isNotBlank()) return@runCatching text
            }
            null
        }.getOrNull()
    }

    internal fun extractReminderJson(
        modelText: String,
        rawTranscript: String,
        zoneId: ZoneId,
        source: CaptureSource,
        nowMillis: Long? = null,
    ): ParsedReminderResult? {
        val cleaned = modelText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val jsonStr = cleaned.substring(start, end + 1)

        return runCatching {
            val obj = JSONObject(jsonStr)
            val rawClean = obj.optString("clean_text", "").trim().ifEmpty { rawTranscript }
            val now = nowMillis ?: System.currentTimeMillis()
            val llmNote = obj.optBoolean("is_note", false)
            val declarativeNote = LocalReminderRephraser.isDeclarativeNoteIntent(rawTranscript)
            val localDetectedNote = LocalReminderRephraser.detectNoteIntent(rawTranscript, now, zoneId)
            val ambiguousNoteWithTime = LocalReminderRephraser.isAmbiguousNoteWithTime(rawTranscript, now, zoneId)
            val localRecurrence = LocalRecurrenceParser.parse(rawTranscript)
            val rawHasTime = LocalTimeParser.parse(rawTranscript, now, zoneId).hasTime

            if (ambiguousNoteWithTime ||
                (llmNote && !declarativeNote && !localDetectedNote && (rawHasTime || localRecurrence.rule.isRepeating))
            ) {
                val confirmText = rawClean.ifBlank { rawTranscript }
                    .replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
                return@runCatching ParsedReminderResult(
                    rawTranscript = rawTranscript,
                    cleanText = confirmText,
                    hasTime = false,
                    triggerAtMillis = null,
                    captureSource = source,
                    isNote = false,
                    recurrence = localRecurrence.rule.sanitized(),
                )
            }
            val isNote = llmNote || localDetectedNote
            if (isNote) {
                val strippedNote = LocalReminderRephraser.stripNotePhrases(rawClean)
                    .ifBlank { rawClean }
                    .replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
                return@runCatching ParsedReminderResult(
                    rawTranscript = rawTranscript,
                    cleanText = strippedNote,
                    hasTime = false,
                    triggerAtMillis = null,
                    captureSource = source,
                    isNote = true,
                    recurrence = RecurrenceRule.NONE,
                )
            }
            val cleanText = rawClean
            val llmRecurrence = parseRecurrenceJson(obj.optJSONObject("recurrence"))
            val hasExplicitRecurrence = obj.has("recurrence") && !obj.isNull("recurrence")
            val recurrence = if (hasExplicitRecurrence) llmRecurrence else localRecurrence.rule.sanitized()
            val hasTime = obj.optBoolean("has_time", false)
            val isoRaw = if (obj.isNull("trigger_iso")) "" else obj.optString("trigger_iso", "").trim()

            val parsedMillis = if (hasTime && isoRaw.isNotEmpty() && isoRaw != "null") {
                parseIsoLocalMillis(isoRaw, zoneId)
            } else {
                null
            }
            val validFuture = if (nowMillis != null) {
                LocalTimeParser.isValidFutureTrigger(parsedMillis, nowMillis)
            } else {
                parsedMillis != null
            }
            val validMillis = if (hasTime && validFuture) parsedMillis else null

            if (recurrence.isRepeating) {
                return@runCatching if (validMillis != null) {
                    val (alignedTrigger, anchoredRule) = RecurrenceCalculator.alignFirstTrigger(
                        rule = recurrence,
                        desiredTriggerMillis = validMillis,
                        nowMillis = now,
                        zoneId = zoneId,
                    )
                    ParsedReminderResult(
                        rawTranscript = rawTranscript,
                        cleanText = cleanText,
                        hasTime = true,
                        triggerAtMillis = alignedTrigger,
                        captureSource = source,
                        isNote = false,
                        recurrence = anchoredRule,
                    )
                } else {
                    ParsedReminderResult(
                        rawTranscript = rawTranscript,
                        cleanText = cleanText,
                        hasTime = false,
                        triggerAtMillis = null,
                        captureSource = source,
                        isNote = false,
                        recurrence = recurrence.sanitized(),
                    )
                }
            }

            ParsedReminderResult(
                rawTranscript = rawTranscript,
                cleanText = cleanText,
                hasTime = validMillis != null,
                triggerAtMillis = validMillis,
                captureSource = source,
                isNote = false,
                recurrence = RecurrenceRule.NONE,
            )
        }.getOrNull()
    }

    private fun parseRecurrenceJson(obj: JSONObject?): RecurrenceRule {
        if (obj == null) return RecurrenceRule.NONE
        val type = when (obj.optString("type", "none").trim().lowercase(Locale.ROOT)) {
            "daily" -> RecurrenceType.DAILY
            "every_n_days", "alternate_days", "alternative_days" -> RecurrenceType.EVERY_N_DAYS
            "weekly" -> RecurrenceType.WEEKLY
            "monthly" -> RecurrenceType.MONTHLY
            "yearly", "annually" -> RecurrenceType.YEARLY
            else -> RecurrenceType.NONE
        }
        if (type == RecurrenceType.NONE) return RecurrenceRule.NONE
        val days = buildSet {
            obj.optJSONArray("days_of_week")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optInt(i, -1)
                    if (v in 1..7) add(v)
                }
            }
        }
        val months = buildSet {
            obj.optJSONArray("months_of_year")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optInt(i, -1)
                    if (v in 1..12) add(v)
                }
            }
        }
        val dom = if (obj.has("day_of_month") && !obj.isNull("day_of_month")) {
            obj.optInt("day_of_month", -1).takeIf { it in 1..31 }
        } else {
            null
        }
        return RecurrenceRule(
            type = type,
            interval = obj.optInt("interval", 1),
            daysOfWeek = days,
            monthsOfYear = months,
            dayOfMonth = dom,
        ).sanitized()
    }

    private fun parseIsoLocalMillis(raw: String, zoneId: ZoneId): Long? {
        val normalized = raw.replace(" ", "T").take(16)
        return runCatching {
            val ldt = LocalDateTime.parse(normalized, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
            ldt.atZone(zoneId).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun transcribeOpenAi(wavBytes: ByteArray, baseUrl: String, modelId: String, apiKey: String): String {
        val base = validateHttpsBaseUrl(baseUrl)
        val boundary = "----RemindBoundary${UUID.randomUUID()}"
        val conn = (URL("$base/audio/transcriptions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            DataOutputStream(BufferedOutputStream(conn.outputStream)).use { out ->
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
                out.write(modelId.trim().toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n")

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n")
                out.writeBytes("Content-Type: audio/wav\r\n\r\n")
                out.write(wavBytes)
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            val body = readResponse(conn)
            return JSONObject(body).optString("text", "").trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun transcribeGemini(wavBytes: ByteArray, baseUrl: String, modelId: String, apiKey: String): String {
        val root = validateHttpsBaseUrl(baseUrl)
        val model = encodePathSegment(modelId.trim().removePrefix("models/"))
        val endpoint = "$root/v1beta/models/$model:generateContent"
        val base64Audio = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray()
                            .put(JSONObject().put("text", "Transcribe this spoken reminder exactly. Return only the spoken text."))
                            .put(
                                JSONObject().put(
                                    "inline_data",
                                    JSONObject()
                                        .put("mime_type", "audio/wav")
                                        .put("data", base64Audio),
                                ),
                            ),
                    ),
                ),
            )
        }
        val body = postJson(endpoint, payload.toString(), mapOf("x-goog-api-key" to apiKey))
        return parseGeminiRewriteResponse(body)?.trim() ?: ""
    }

    private fun callOpenAiChat(baseUrl: String, modelId: String, apiKey: String, prompt: String): String {
        val base = validateHttpsBaseUrl(baseUrl)
        val payload = JSONObject().apply {
            put("model", modelId.trim())
            put("temperature", 0.1)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt),
                ),
            )
        }
        val body = postJson(
            url = "$base/chat/completions",
            jsonBody = payload.toString(),
            headers = mapOf("Authorization" to "Bearer $apiKey"),
        )
        return parseOpenAiRewriteResponse(body) ?: error("Missing choices")
    }

    private fun callGeminiText(baseUrl: String, modelId: String, apiKey: String, prompt: String): String {
        val root = validateHttpsBaseUrl(baseUrl)
        val encoded = encodePathSegment(modelId.trim().removePrefix("models/"))
        val endpoint = "$root/v1beta/models/$encoded:generateContent"
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt)),
                    ),
                ),
            )
            put("generationConfig", JSONObject().put("temperature", 0.1))
        }
        val body = postJson(endpoint, payload.toString(), mapOf("x-goog-api-key" to apiKey))
        return parseGeminiRewriteResponse(body) ?: error("Missing candidates")
    }

    private fun callAnthropicMessages(baseUrl: String, modelId: String, apiKey: String, prompt: String): String {
        val root = validateHttpsBaseUrl(baseUrl)
        val endpoint = if (root.endsWith("/v1/messages")) root else "$root/v1/messages"
        val payload = JSONObject().apply {
            put("model", modelId.trim())
            put("max_tokens", 512)
            put("temperature", 0.1)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt),
                ),
            )
        }
        val body = postJson(
            url = endpoint,
            jsonBody = payload.toString(),
            headers = mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to "2023-06-01",
            ),
        )
        return parseAnthropicRewriteResponse(body) ?: error("Missing content")
    }

    private fun postJson(url: String, jsonBody: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val code = conn.responseCode
        if (code !in 200..299) {
            throw HttpStatusException(code)
        }
        val stream = conn.inputStream ?: return ""
        return readBoundedText(stream)
    }

    private fun readBoundedText(stream: InputStream): String {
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
}
