package com.portfolio.remind.voice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real-time OkHttp WebSocket client for Gemini Live transcription models
 * (`gemini-transcribe-live-1`, `gemini-3.5-transcribe-live`).
 * Authenticates via `x-goog-api-key` header (never query string) and keeps a
 * 1.5s pre-connect PCM buffer so opening words are never clipped.
 */
class GeminiLiveTranscribeEngine(
    private val client: WebSocket.Factory,
    private val baseUrl: String,
    private val apiKey: String,
    private val modelId: String,
    private val postFinishIdleMs: Long = DEFAULT_POST_FINISH_IDLE_MS,
    private val initialTailWaitMs: Long = DEFAULT_INITIAL_TAIL_WAIT_MS,
) {
    private val lock = Any()
    private val reducer = TranscriptReducer(
        replaceOnFinal = GeminiLiveProtocol.isDedicatedTranscribeModel(modelId),
    )
    private val preConnectBuffer = ArrayDeque<ByteArray>()
    private var preConnectBytes = 0

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var setupCompleted = false

    private val finishing = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val finishDeferred = CompletableDeferred<String>()
    private val postFinishTranscriptPulse = Channel<Unit>(Channel.CONFLATED)

    private var onLiveText: ((String) -> Unit)? = null
    private var onError: ((String) -> Unit)? = null

    fun start(
        onLiveText: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        this.onLiveText = onLiveText
        this.onError = onError

        val wsUrl = runCatching { GeminiLiveProtocol.buildWebSocketUrl(baseUrl) }
            .getOrElse {
                onError("Invalid HTTPS endpoint for Live WS.")
                return
            }

        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || cleanKey.any { it.code !in 0x20..0x7E }) {
            onError("Invalid characters in API key.")
            return
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(lock) {
                    if (closed.get()) {
                        runCatching { webSocket.cancel() }
                        return
                    }
                    this@GeminiLiveTranscribeEngine.webSocket = webSocket
                }
                webSocket.send(GeminiLiveProtocol.buildSetupJson(modelId))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handlePayload(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handlePayload(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                completeIfPending()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closed.get() && !finishing.get()) {
                    val hint = when (code) {
                        1008 -> "Live session rejected (1008). Check API key or model."
                        1007 -> "Invalid Live WS setup (1007)."
                        else -> "Live session closed ($code)."
                    }
                    this@GeminiLiveTranscribeEngine.onError?.invoke(hint)
                }
                completeIfPending()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed.get() && !finishing.get()) {
                    val code = response?.code
                    val hint = if (code != null) {
                        "Live WS failed (HTTP $code)."
                    } else {
                        "Live WS failed (${t::class.simpleName ?: "NetworkError"})."
                    }
                    this@GeminiLiveTranscribeEngine.onError?.invoke(hint)
                }
                completeIfPending()
            }
        }

        val opened = runCatching {
            val request = Request.Builder()
                .url(wsUrl)
                .header("x-goog-api-key", cleanKey)
                .build()
            client.newWebSocket(request, listener)
        }.getOrElse {
            onError("Could not initialize Live WS connection.")
            return
        }

        synchronized(lock) {
            if (closed.get()) {
                runCatching { opened.cancel() }
            } else {
                webSocket = opened
            }
        }
    }

    fun sendPcm16k(pcmBytes: ByteArray, length: Int) {
        if (closed.get() || finishing.get() || length <= 0) return
        val copy = pcmBytes.copyOf(length)
        synchronized(lock) {
            if (closed.get() || finishing.get()) return
            if (!setupCompleted) {
                preConnectBuffer.addLast(copy)
                preConnectBytes += copy.size
                while (preConnectBytes > MAX_PRECONNECT_BYTES && preConnectBuffer.isNotEmpty()) {
                    preConnectBytes -= preConnectBuffer.removeFirst().size
                }
                return
            }
            webSocket?.send(GeminiLiveProtocol.buildAudioChunkJson(copy, copy.size, 16_000))
        }
    }

    suspend fun finishAndAwaitFinal(timeoutMs: Long = 5_000L): String {
        val isPrimary = finishing.compareAndSet(false, true)
        var hadTranscriptAtFinish = false
        if (isPrimary) {
            synchronized(lock) {
                hadTranscriptAtFinish = reducer.bestFinalText().isNotBlank()
                val ws = webSocket
                if (ws != null && setupCompleted) {
                    ws.send(GeminiLiveProtocol.buildAudioStreamEndJson())
                } else if (ws == null) {
                    completeIfPending()
                }
                Unit
            }
        }
        var timedOutOrCancelled = false
        val result = try {
            val awaited = withTimeoutOrNull(timeoutMs) {
                if (isPrimary) {
                    awaitFinishOrIdle(hadTranscriptAtFinish)
                } else {
                    finishDeferred.await()
                }
            }
            if (awaited == null) {
                timedOutOrCancelled = true
                synchronized(lock) { reducer.bestFinalText() }
            } else {
                awaited
            }
        } catch (e: CancellationException) {
            timedOutOrCancelled = true
            throw e
        } finally {
            if (isPrimary || timedOutOrCancelled) {
                if (timedOutOrCancelled) {
                    cancelSocket()
                } else {
                    closeCleanly()
                }
            }
        }
        return result.trim()
    }

    private suspend fun awaitFinishOrIdle(hadTranscriptAtFinish: Boolean): String = coroutineScope {
        val idleWatcher = launch {
            if (hadTranscriptAtFinish) {
                val firstLate = withTimeoutOrNull(initialTailWaitMs) {
                    postFinishTranscriptPulse.receive()
                }
                if (firstLate == null) {
                    completeIfPending()
                    return@launch
                }
            } else {
                postFinishTranscriptPulse.receive()
            }
            while (true) {
                val next = withTimeoutOrNull(postFinishIdleMs) {
                    postFinishTranscriptPulse.receive()
                }
                if (next == null) {
                    completeIfPending()
                    break
                }
            }
        }
        try {
            finishDeferred.await()
        } finally {
            idleWatcher.cancel()
        }
    }

    fun cancel() {
        closed.set(true)
        completeIfPending()
        cancelSocket()
    }

    private fun handlePayload(rawJson: String) {
        if (closed.get()) return
        for (event in GeminiLiveProtocol.parseServerMessage(rawJson)) {
            if (closed.get()) return
            when (event) {
                LiveServerEvent.SetupComplete -> {
                    synchronized(lock) {
                        if (closed.get()) return
                        setupCompleted = true
                        val ws = webSocket
                        if (ws != null) {
                            while (preConnectBuffer.isNotEmpty()) {
                                val chunk = preConnectBuffer.removeFirst()
                                ws.send(GeminiLiveProtocol.buildAudioChunkJson(chunk, chunk.size, 16_000))
                            }
                            preConnectBytes = 0
                            if (finishing.get()) {
                                ws.send(GeminiLiveProtocol.buildAudioStreamEndJson())
                            }
                        }
                    }
                }
                is LiveServerEvent.InterimTranscript -> {
                    val display = synchronized(lock) {
                        reducer.onInterim(event.text)
                        reducer.liveDisplayText()
                    }
                    if (display.isNotBlank()) {
                        onLiveText?.invoke(display)
                        if (finishing.get()) postFinishTranscriptPulse.trySend(Unit)
                    }
                }
                is LiveServerEvent.FinalTranscript -> {
                    val text = synchronized(lock) {
                        reducer.onFinal(event.text)
                        reducer.finalText
                    }
                    if (text.isNotBlank()) {
                        onLiveText?.invoke(text)
                        if (finishing.get()) postFinishTranscriptPulse.trySend(Unit)
                    }
                }
                LiveServerEvent.TurnComplete -> {
                    if (finishing.get()) completeIfPending()
                }
                is LiveServerEvent.GoAway -> {
                    if (finishing.get()) {
                        completeIfPending()
                    } else if (!closed.get()) {
                        onError?.invoke("Live session expired.")
                        completeIfPending()
                    }
                }
            }
        }
    }

    private fun completeIfPending() {
        if (!finishDeferred.isCompleted) {
            val best = synchronized(lock) { reducer.bestFinalText() }
            finishDeferred.complete(best)
        }
    }

    private fun closeCleanly() {
        closed.set(true)
        val ws = synchronized(lock) {
            val cur = webSocket
            webSocket = null
            cur
        }
        runCatching { ws?.close(1000, "Done") }
    }

    private fun cancelSocket() {
        closed.set(true)
        val ws = synchronized(lock) {
            val cur = webSocket
            webSocket = null
            cur
        }
        runCatching { ws?.cancel() }
    }

    companion object {
        // 1.5 seconds of 16 kHz mono 16-bit PCM
        private const val MAX_PRECONNECT_BYTES = 48_000
        const val DEFAULT_POST_FINISH_IDLE_MS = 350L
        const val DEFAULT_INITIAL_TAIL_WAIT_MS = 350L

        suspend fun testLiveHandshake(
            client: WebSocket.Factory,
            baseUrl: String,
            apiKey: String,
            modelId: String,
            timeoutMs: Long = 10_000L,
        ): Result<String> {
            val deferred = CompletableDeferred<Result<String>>()
            val wsUrl = runCatching { GeminiLiveProtocol.buildWebSocketUrl(baseUrl) }
                .getOrElse { return Result.failure(IllegalArgumentException("HTTPS base URL required")) }
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty() || cleanKey.any { it.code !in 0x20..0x7E }) {
                return Result.failure(IllegalArgumentException("Invalid characters in API key"))
            }

            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(GeminiLiveProtocol.buildSetupJson(modelId))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (GeminiLiveProtocol.parseServerMessage(text).any { it is LiveServerEvent.SetupComplete }) {
                        if (!deferred.isCompleted) {
                            deferred.complete(Result.success("Live WS connected ($modelId ready)"))
                        }
                        webSocket.close(1000, "OK")
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    onMessage(webSocket, bytes.utf8())
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!deferred.isCompleted) {
                        deferred.complete(Result.failure(IllegalStateException("Live WS closed ($code)")))
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!deferred.isCompleted) {
                        val code = response?.code
                        val label = if (code != null) "HTTP $code" else (t::class.simpleName ?: "NetworkError")
                        deferred.complete(Result.failure(IllegalStateException("Live WS failed ($label)")))
                    }
                }
            }

            val ws = runCatching {
                val request = Request.Builder()
                    .url(wsUrl)
                    .header("x-goog-api-key", cleanKey)
                    .build()
                client.newWebSocket(request, listener)
            }.getOrElse {
                return Result.failure(IllegalStateException("Could not initialize Live WS connection"))
            }

            var timedOutOrCancelled = false
            val outcome = try {
                val awaited = withTimeoutOrNull(timeoutMs) { deferred.await() }
                if (awaited == null) {
                    timedOutOrCancelled = true
                    Result.failure(IllegalStateException("Live WS handshake timed out"))
                } else {
                    awaited
                }
            } catch (e: CancellationException) {
                timedOutOrCancelled = true
                throw e
            } finally {
                if (timedOutOrCancelled) {
                    runCatching { ws.cancel() }
                } else {
                    runCatching { ws.close(1000, "Done") }
                }
            }
            return outcome
        }
    }
}
