package com.portfolio.remind.voice

import com.portfolio.remind.domain.CloudVoicePipeline
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Base64

sealed class LiveServerEvent {
    data object SetupComplete : LiveServerEvent()
    data class InterimTranscript(val text: String) : LiveServerEvent()
    data class FinalTranscript(val text: String) : LiveServerEvent()
    data object TurnComplete : LiveServerEvent()
    data class GoAway(val timeLeft: String?) : LiveServerEvent()
}

/**
 * Wire serializer/parser for Gemini Live API v1beta (BidiGenerateContent),
 * supporting `gemini-transcribe-live-1` and `gemini-3.5-transcribe-live`.
 */
object GeminiLiveProtocol {

    fun buildWebSocketUrl(baseHttpUrl: String): String {
        val validated = CloudVoicePipeline.validateHttpsBaseUrl(baseHttpUrl)
        val uri = URI(validated)
        val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.rawPath.orEmpty().trimEnd('/')
        return "wss://${uri.host}$portSuffix$path/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }

    fun isDedicatedTranscribeModel(modelId: String): Boolean =
        modelId.lowercase().contains("transcribe")

    fun buildSetupJson(modelId: String): String {
        val normalizedModel = if (modelId.startsWith("models/")) modelId else "models/$modelId"
        val dedicated = isDedicatedTranscribeModel(modelId)

        val generationConfig = JSONObject().apply {
            if (dedicated) {
                put("responseModalities", JSONArray(listOf("TEXT")))
                put("speechConfig", JSONObject().put("voiceConfig", JSONObject()))
            } else {
                put("responseModalities", JSONArray(listOf("AUDIO")))
            }
        }
        val transcriptionConfig = JSONObject().apply {
            if (dedicated) {
                put("mode", "SMART")
            }
        }
        val setup = JSONObject().apply {
            put("model", normalizedModel)
            put("generationConfig", generationConfig)
            put("inputAudioTranscription", transcriptionConfig)
        }
        return JSONObject().put("setup", setup).toString()
    }

    fun buildAudioChunkJson(pcmBytes: ByteArray, length: Int = pcmBytes.size, sampleRateHz: Int = 16_000): String {
        val slice = if (length == pcmBytes.size) pcmBytes else pcmBytes.copyOf(length)
        val encoded = Base64.getEncoder().encodeToString(slice)
        val audio = JSONObject()
            .put("mimeType", "audio/pcm;rate=$sampleRateHz")
            .put("data", encoded)
        return JSONObject()
            .put("realtimeInput", JSONObject().put("audio", audio))
            .toString()
    }

    fun buildAudioStreamEndJson(): String =
        JSONObject().put("realtimeInput", JSONObject().put("audioStreamEnd", true)).toString()

    fun parseServerMessage(rawJson: String): List<LiveServerEvent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val events = mutableListOf<LiveServerEvent>()

        if (root.has("setupComplete")) {
            events.add(LiveServerEvent.SetupComplete)
        }
        root.optJSONObject("goAway")?.let { goAway ->
            events.add(LiveServerEvent.GoAway(goAway.optString("timeLeft", "").ifBlank { null }))
        }
        root.optJSONObject("serverContent")?.let { sc ->
            if (sc.has("interimInputTranscription") && !sc.isNull("interimInputTranscription")) {
                val text = sc.optJSONObject("interimInputTranscription")?.optString("text", "").orEmpty()
                events.add(LiveServerEvent.InterimTranscript(text))
            }
            if (sc.has("inputTranscription") && !sc.isNull("inputTranscription")) {
                val obj = sc.optJSONObject("inputTranscription")
                val text = if (obj != null && obj.has("text") && !obj.isNull("text")) {
                    obj.optString("text", "")
                } else {
                    ""
                }
                events.add(LiveServerEvent.FinalTranscript(text))
            }
            if (sc.optBoolean("generationComplete", false) || sc.optBoolean("turnComplete", false)) {
                events.add(LiveServerEvent.TurnComplete)
            }
        }
        return events
    }
}

class TranscriptReducer(private val replaceOnFinal: Boolean = true) {
    var finalText: String = ""
        private set

    var interimText: String = ""
        private set

    fun onInterim(text: String) {
        interimText = text
    }

    fun onFinal(text: String) {
        if (text.isBlank()) return
        finalText = if (replaceOnFinal) {
            text
        } else {
            (finalText + " " + text).trim()
        }
        interimText = ""
    }

    fun liveDisplayText(): String {
        val f = finalText.trim()
        val i = interimText.trim()
        return when {
            f.isEmpty() -> i
            i.isEmpty() -> f
            replaceOnFinal && i.startsWith(f, ignoreCase = true) -> i
            else -> "$f $i"
        }
    }

    fun bestFinalText(): String {
        return if (replaceOnFinal) {
            val f = finalText.trim()
            val i = interimText.trim()
            if (i.length > f.length && i.startsWith(f, ignoreCase = true)) i else f.ifEmpty { i }
        } else {
            listOf(finalText.trim(), interimText.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        }
    }
}
