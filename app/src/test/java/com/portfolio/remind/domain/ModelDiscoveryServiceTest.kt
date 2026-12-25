package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ModelDiscoveryServiceTest {

    private fun jsonResponse(request: okhttp3.Request, body: String, code: Int = 200): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "ERR")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    @Test
    fun geminiPaginationCapsAtFivePagesAndUsesHeaderAuthOnly() = runTest {
        var calls = 0
        val seenUrls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                calls++
                seenUrls.add(req.url.toString())
                assertEquals("AIzaSecretHeaderKey", req.header("x-goog-api-key"))
                assertFalse(req.url.toString().contains("key="))
                val body = """
                    {
                      "models": [
                        {
                          "name": "models/gemini-3.5-flash-lite",
                          "displayName": "Gemini 3.5 Flash-Lite",
                          "supportedGenerationMethods": ["generateContent"]
                        },
                        {
                          "name": "models/gemini-transcribe-live-$calls",
                          "displayName": "Live $calls",
                          "supportedGenerationMethods": ["bidiGenerateContent"]
                        }
                      ],
                      "nextPageToken": "page_${calls + 1}"
                    }
                """.trimIndent()
                jsonResponse(req, body)
            }
            .build()

        val service = ModelDiscoveryService(client)
        val res = service.discoverModels(ApiProviderProfile.defaultGeminiProfile(), "AIzaSecretHeaderKey")

        assertTrue(res.isSuccess)
        assertEquals(5, calls)
        assertEquals(5, res.getOrThrow().voiceModels.size)
        assertTrue(seenUrls.all { !it.contains("key=") })
    }

    @Test
    fun oversizedResponseIsRejectedAt512KbCap() = runTest {
        val hugePayload = "a".repeat((512 * 1024) + 128)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                jsonResponse(chain.request(), """{"data":[{"id":"$hugePayload"}]}""")
            }
            .build()

        val service = ModelDiscoveryService(client)
        val res = service.discoverModels(ApiProviderProfile.defaultOpenAiProfile(), "sk-test-key")

        assertTrue(res.isFailure)
        assertEquals("Response exceeded safety size limit.", res.exceptionOrNull()?.message)
    }

    @Test
    fun rejectsNonAsciiKeyAndInvalidBaseUrlsBeforeNetworkCall() = runTest {
        var calls = 0
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                calls++
                jsonResponse(chain.request(), """{"data":[]}""")
            }
            .build()
        val service = ModelDiscoveryService(client)

        val badKey = service.discoverModels(ApiProviderProfile.defaultOpenAiProfile(), "sk-bad\u200Bkey")
        assertTrue(badKey.isFailure)

        val loopback = service.discoverModels(
            ApiProviderProfile(
                id = "custom_local",
                name = "Loopback",
                type = ApiProviderType.OPENAI_COMPATIBLE,
                baseUrl = "https://127.0.0.1/v1",
            ),
            "sk-valid",
        )
        assertTrue(loopback.isFailure)

        val withQuery = service.discoverModels(
            ApiProviderProfile(
                id = "custom_q",
                name = "Query",
                type = ApiProviderType.OPENAI_COMPATIBLE,
                baseUrl = "https://api.example.com/v1?x=1",
            ),
            "sk-valid",
        )
        assertTrue(withQuery.isFailure)
        assertEquals(0, calls)
    }

    @Test
    fun sanitizeDiscoveryErrorCoversCommonFailures() {
        val service = ModelDiscoveryService(OkHttpClient())
        assertTrue(service.sanitizeDiscoveryError(IllegalStateException("HTTP 401")).contains("Authentication failed"))
        assertTrue(service.sanitizeDiscoveryError(IllegalStateException("HTTP 403")).contains("Authentication failed"))
        assertTrue(service.sanitizeDiscoveryError(IllegalStateException("HTTP 404")).contains("not found"))
        assertTrue(service.sanitizeDiscoveryError(IllegalStateException("HTTP 429")).contains("Rate limited"))
        assertTrue(service.sanitizeDiscoveryError(IllegalStateException("HTTP 500")).contains("HTTP 500"))
        assertEquals(
            "Response exceeded safety size limit.",
            service.sanitizeDiscoveryError(IllegalStateException("Response too large")),
        )
        assertTrue(service.sanitizeDiscoveryError(IOException("boom")).contains("IOException"))
    }
}
