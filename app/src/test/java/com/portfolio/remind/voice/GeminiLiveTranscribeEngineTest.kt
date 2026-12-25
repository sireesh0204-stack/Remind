package com.portfolio.remind.voice

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GeminiLiveTranscribeEngineTest {

    private class FakeWebSocket(
        private val req: Request,
    ) : WebSocket {
        val sentMessages = mutableListOf<String>()
        var closeCalls = 0
        var cancelCalls = 0

        override fun request(): Request = req
        override fun queueSize(): Long = 0L

        override fun send(text: String): Boolean {
            synchronized(sentMessages) { sentMessages.add(text) }
            return true
        }

        override fun send(bytes: ByteString): Boolean = send(bytes.utf8())

        override fun close(code: Int, reason: String?): Boolean {
            closeCalls++
            return true
        }

        override fun cancel() {
            cancelCalls++
        }
    }

    private class FakeWebSocketFactory : WebSocket.Factory {
        var openCount = 0
        var lastRequest: Request? = null
        var lastListener: WebSocketListener? = null
        var lastSocket: FakeWebSocket? = null

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            openCount++
            lastRequest = request
            lastListener = listener
            val ws = FakeWebSocket(request)
            lastSocket = ws
            return ws
        }

        fun fakeOpenResponse(): Response = Response.Builder()
            .request(lastRequest!!)
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()
    }

    @Test
    fun startRejectsNonAsciiKeyWithoutOpeningSocketOrLeakingSecret() {
        val factory = FakeWebSocketFactory()
        val secret = "AIzaTest\u200BSecretValue123"
        var capturedError: String? = null
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = secret,
            modelId = "gemini-transcribe-live-1",
        )

        engine.start(onLiveText = {}, onError = { capturedError = it })

        assertEquals(0, factory.openCount)
        assertNotNull(capturedError)
        assertFalse(capturedError!!.contains("AIzaTest"))
        assertFalse(capturedError!!.contains("SecretValue123"))
    }

    @Test
    fun testLiveHandshakeRejectsNonAsciiKeyWithoutLeakingSecret() = runTest {
        val factory = FakeWebSocketFactory()
        val secret = "AIzaBad\u201CKey999"

        val result = GeminiLiveTranscribeEngine.testLiveHandshake(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = secret,
            modelId = "gemini-transcribe-live-1",
        )

        assertTrue(result.isFailure)
        assertEquals(0, factory.openCount)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertFalse(msg.contains("AIzaBad"))
        assertFalse(msg.contains("Key999"))
    }

    @Test
    fun preConnectRingEvictsOldestChunkAndFlushesInOrderOnSetupComplete() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!
        assertEquals("AIzaValidAsciiKey", factory.lastRequest!!.header("x-goog-api-key"))
        assertFalse(factory.lastRequest!!.url.toString().contains("key="))

        // 3 x 20,000 bytes = 60,000 > 48,000 byte cap, so chunk 1 must be evicted.
        engine.sendPcm16k(ByteArray(20_000) { 1 }, 20_000)
        engine.sendPcm16k(ByteArray(20_000) { 2 }, 20_000)
        engine.sendPcm16k(ByteArray(20_000) { 3 }, 20_000)

        listener.onOpen(ws, factory.fakeOpenResponse())
        listener.onMessage(ws, """{"setupComplete":{}}""")

        assertEquals(3, ws.sentMessages.size)
        assertTrue(ws.sentMessages[0].contains("\"setup\""))
        val firstAudio = JSONObject(ws.sentMessages[1])
            .getJSONObject("realtimeInput").getJSONObject("audio").getString("data")
        val secondAudio = JSONObject(ws.sentMessages[2])
            .getJSONObject("realtimeInput").getJSONObject("audio").getString("data")
        assertEquals(2, java.util.Base64.getDecoder().decode(firstAudio)[0].toInt())
        assertEquals(3, java.util.Base64.getDecoder().decode(secondAudio)[0].toInt())

        engine.cancel()
        assertTrue(ws.cancelCalls > 0)
    }

    @Test
    fun postFinishSetupCompleteFlushesBufferSendsAudioEndAndHandlesEmptyTranscription() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
            postFinishIdleMs = 60L,
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!

        engine.sendPcm16k(ByteArray(100) { 7 }, 100)

        launch {
            delay(10L)
            listener.onOpen(ws, factory.fakeOpenResponse())
            listener.onMessage(ws, """{"setupComplete":{}}""")
            delay(10L)
            listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Call mom at 6 pm"}}}""")
            delay(10L)
            // Empty trailing inputTranscription must NOT wipe prior finalized transcript.
            listener.onMessage(ws, """{"serverContent":{"inputTranscription":{}}}""")
            delay(10L)
            listener.onMessage(ws, """{"serverContent":{"turnComplete":true}}""")
        }

        val finalText = engine.finishAndAwaitFinal(timeoutMs = 1_000L)
        assertEquals("Call mom at 6 pm", finalText)
        assertTrue(ws.sentMessages.any { it.contains("\"audioStreamEnd\":true") })
        assertTrue(ws.closeCalls > 0)
        assertEquals(0, ws.cancelCalls)
    }

    @Test
    fun postFinishWaitsForLateFinalTranscriptWithIdleDebounce() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
            postFinishIdleMs = 80L,
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!
        listener.onOpen(ws, factory.fakeOpenResponse())
        listener.onMessage(ws, """{"setupComplete":{}}""")

        launch {
            delay(10L)
            listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Buy milk"}}}""")
            delay(40L)
            listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Buy milk at 7 pm"}}}""")
        }

        val finalText = engine.finishAndAwaitFinal(timeoutMs = 2_000L)
        assertEquals("Buy milk at 7 pm", finalText)
        assertTrue(ws.closeCalls > 0)
        assertEquals(0, ws.cancelCalls)
    }

    @Test
    fun finishTimeoutCancelsSocket() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!

        val finalText = engine.finishAndAwaitFinal(timeoutMs = 150L)
        assertEquals("", finalText)
        assertTrue(ws.cancelCalls > 0)
    }

    @Test
    fun testLiveHandshakeHandlesSuccessBinaryFailureAndTimeout() = runTest {
        // Text SetupComplete success
        val okFactory = FakeWebSocketFactory()
        launch {
            delay(10L)
            okFactory.lastListener!!.onOpen(okFactory.lastSocket!!, okFactory.fakeOpenResponse())
            okFactory.lastListener!!.onMessage(okFactory.lastSocket!!, """{"setupComplete":{}}""")
        }
        val okRes = GeminiLiveTranscribeEngine.testLiveHandshake(
            client = okFactory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidKey",
            modelId = "gemini-transcribe-live-1",
            timeoutMs = 500L,
        )
        assertTrue(okRes.isSuccess)
        assertTrue(okFactory.lastSocket!!.closeCalls > 0)
        assertEquals(0, okFactory.lastSocket!!.cancelCalls)

        // Binary SetupComplete success
        val binFactory = FakeWebSocketFactory()
        launch {
            delay(10L)
            binFactory.lastListener!!.onOpen(binFactory.lastSocket!!, binFactory.fakeOpenResponse())
            binFactory.lastListener!!.onMessage(binFactory.lastSocket!!, """{"setupComplete":{}}""".encodeUtf8())
        }
        val binRes = GeminiLiveTranscribeEngine.testLiveHandshake(
            client = binFactory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidKey",
            modelId = "gemini-transcribe-live-1",
            timeoutMs = 500L,
        )
        assertTrue(binRes.isSuccess)

        // HTTP 401 failure
        val failFactory = FakeWebSocketFactory()
        launch {
            delay(10L)
            val resp = Response.Builder()
                .request(failFactory.lastRequest!!)
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .build()
            failFactory.lastListener!!.onFailure(failFactory.lastSocket!!, IOException("bad"), resp)
        }
        val failRes = GeminiLiveTranscribeEngine.testLiveHandshake(
            client = failFactory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidKey",
            modelId = "gemini-transcribe-live-1",
            timeoutMs = 500L,
        )
        assertTrue(failRes.isFailure)
        assertTrue(failRes.exceptionOrNull()?.message.orEmpty().contains("HTTP 401"))

        // Timeout calls ws.cancel()
        val timeoutFactory = FakeWebSocketFactory()
        val timeoutRes = GeminiLiveTranscribeEngine.testLiveHandshake(
            client = timeoutFactory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidKey",
            modelId = "gemini-transcribe-live-1",
            timeoutMs = 150L,
        )
        assertTrue(timeoutRes.isFailure)
        assertTrue(timeoutRes.exceptionOrNull()?.message.orEmpty().contains("timed out"))
        assertTrue(timeoutFactory.lastSocket!!.cancelCalls > 0)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun finishCompletesFastWhenTranscriptAlreadyPresentBeforeDone() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
            postFinishIdleMs = 80L,
            initialTailWaitMs = 80L,
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!
        listener.onOpen(ws, factory.fakeOpenResponse())
        listener.onMessage(ws, """{"setupComplete":{}}""")
        listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Pay electricity bill"}}}""")

        val startedAt = testScheduler.currentTime
        val finalText = engine.finishAndAwaitFinal(timeoutMs = 5_000L)
        val elapsed = testScheduler.currentTime - startedAt

        assertEquals("Pay electricity bill", finalText)
        assertTrue("Expected fast finish (< 500ms), was ${elapsed}ms", elapsed < 500L)
        assertTrue(ws.closeCalls > 0)
        assertEquals(0, ws.cancelCalls)
    }

    @Test
    fun finishStillCapturesLateTrailingWordsAfterExistingTranscript() = runTest {
        val factory = FakeWebSocketFactory()
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
            postFinishIdleMs = 80L,
            initialTailWaitMs = 80L,
        )
        engine.start(onLiveText = {}, onError = {})
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!
        listener.onOpen(ws, factory.fakeOpenResponse())
        listener.onMessage(ws, """{"setupComplete":{}}""")
        listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Buy milk"}}}""")

        launch {
            delay(40L)
            listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Buy milk at 7 pm"}}}""")
        }

        val finalText = engine.finishAndAwaitFinal(timeoutMs = 5_000L)
        assertEquals("Buy milk at 7 pm", finalText)
        assertTrue(ws.closeCalls > 0)
        assertEquals(0, ws.cancelCalls)
    }

    @Test
    fun onFailureAfterFinishDoesNotInvokeOnError() = runTest {
        val factory = FakeWebSocketFactory()
        var errorCalled = false
        val engine = GeminiLiveTranscribeEngine(
            client = factory,
            baseUrl = "https://generativelanguage.googleapis.com",
            apiKey = "AIzaValidAsciiKey",
            modelId = "gemini-transcribe-live-1",
        )
        engine.start(onLiveText = {}, onError = { errorCalled = true })
        val ws = factory.lastSocket!!
        val listener = factory.lastListener!!
        listener.onOpen(ws, factory.fakeOpenResponse())
        listener.onMessage(ws, """{"setupComplete":{}}""")
        listener.onMessage(ws, """{"serverContent":{"inputTranscription":{"text":"Water plants"}}}""")

        launch {
            delay(10L)
            listener.onFailure(ws, IOException("closed during finish"), null)
        }

        val finalText = engine.finishAndAwaitFinal(timeoutMs = 1_000L)
        assertEquals("Water plants", finalText)
        assertFalse(errorCalled)
    }
}
