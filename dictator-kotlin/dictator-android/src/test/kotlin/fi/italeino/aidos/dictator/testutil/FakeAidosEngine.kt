package fi.italeino.aidos.dictator.testutil

import fi.italeino.aidos.sdk.client.EngineCapabilities
import fi.italeino.aidos.sdk.client.EngineHandshakeResult
import fi.italeino.aidos.sdk.client.EngineHandshakeSource
import fi.italeino.aidos.sdk.client.EngineModel
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

/**
 * A stand-in for Aidos Engine that speaks Engine API v1 (aidos sdk/CONTRACT.md) on a loopback HTTP
 * port: bearer-token auth with `401` on a stale token, `GET /v1/models`, `POST /v1/chat/completions`
 * (JSON and SSE ending in `data: [DONE]`) and `POST /v1/audio/transcriptions` (JSON with a base64
 * WAV in `file`). Use with the real SDK client:
 *
 *     val client = AidosEngineClientFactory.create(engine.handshakeSource)
 *
 * so Dictator's Aidos code is exercised over real HTTP, not against a faked client interface.
 */
class FakeAidosEngine(
    /** What the handshake answers while the app is not approved. */
    var trust: Trust = Trust.APPROVED,
    var models: List<EngineModel> = listOf(EngineModel("llm-1", "llm"), EngineModel("whisper-1", "stt")),
    var chatReply: String = "Hei maailma",
    var streamDeltas: List<String> = listOf("Hei", " maail", "ma"),
    var transcript: String = "tämä on testi"
) {
    enum class Trust { APPROVED, PENDING, DENIED }

    private val server = MockWebServer()
    private val tokenCounter = AtomicInteger(0)

    @Volatile var currentToken: String = "token-0"
        private set
    val handshakes = AtomicInteger(0)

    /** Every request that carried a valid token, as "METHOD path". */
    val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
    val chatBodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    val transcriptionBodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    val headers = java.util.Collections.synchronizedList(mutableListOf<Map<String, String>>())

    /** When set, `/v1/chat/completions` fails with this HTTP status and a structured error. */
    @Volatile var chatFailure: Pair<Int, String>? = null
    /** When set, `/v1/audio/transcriptions` fails with this HTTP status. */
    @Volatile var transcribeFailureStatus: Int? = null

    val handshakeSource = EngineHandshakeSource {
        handshakes.incrementAndGet()
        when (trust) {
            Trust.PENDING -> EngineHandshakeResult.PendingApproval
            Trust.DENIED -> EngineHandshakeResult.Denied
            Trust.APPROVED -> EngineHandshakeResult.Approved(
                port = server.port,
                token = currentToken,
                capabilities = EngineCapabilities(
                    endpoints = listOf("chat.completions", "audio.transcriptions"),
                    models = models
                )
            )
        }
    }

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = route(request)
        }
        server.start(java.net.InetAddress.getLoopbackAddress(), 0)
    }

    /** Engine restarted or the user revoked and re-approved: the old token now gets `401`. */
    fun rotateToken() { currentToken = "token-${tokenCounter.incrementAndGet()}" }

    /** The user revoked the app: every request gets `401` and a new handshake is `DENIED`. */
    fun revoke() { trust = Trust.DENIED }

    fun stop() = server.shutdown()

    private fun route(req: RecordedRequest): MockResponse {
        val auth = req.getHeader("Authorization")
        if (trust != Trust.APPROVED || auth != "Bearer $currentToken") {
            return json(401, error("Invalid or revoked token", "authentication_error", "unauthorized"))
        }
        val path = req.path.orEmpty().substringBefore('?')
        requests += "${req.method} $path"
        headers += req.headers.toMultimap().mapKeys { it.key.lowercase() }.mapValues { it.value.joinToString(",") }
        val body = req.body.readUtf8()
        return when {
            req.method == "GET" && path == "/v1/models" -> json(200, modelsJson())
            req.method == "POST" && path == "/v1/chat/completions" -> chat(body)
            req.method == "POST" && path == "/v1/audio/transcriptions" -> transcribe(body)
            else -> json(404, error("No route $path", "invalid_request_error", "not_found"))
        }
    }

    private fun modelsJson() = models.joinToString(",", """{"object":"list","data":[""", "]}") {
        """{"id":"${it.id}","object":"model","owned_by":"aidos-local","kind":"${it.kind}"}"""
    }

    private fun chat(body: String): MockResponse {
        chatBodies += body
        chatFailure?.let { (status, message) -> return json(status, error(message, "engine_error", "insufficient_memory")) }
        if (!body.contains("\"stream\":true")) {
            return json(
                200,
                """{"id":"c1","object":"chat.completion","created":0,"model":"llm-1","choices":[{"index":0,""" +
                    """"message":{"role":"assistant","content":${q(chatReply)}},"finish_reason":"stop"}],""" +
                    """"usage":{"prompt_tokens":3,"completion_tokens":4,"total_tokens":7}}"""
            )
        }
        val sse = buildString {
            for (d in streamDeltas) {
                append("""data: {"id":"c1","object":"chat.completion.chunk","created":0,"model":"llm-1","choices":[{"index":0,"delta":{"content":${q(d)}}}]}""" + "\n\n")
            }
            append("""data: {"id":"c1","object":"chat.completion.chunk","created":0,"model":"llm-1","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""" + "\n\n")
            append("data: [DONE]\n\n")
        }
        return MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(sse)
    }

    private fun transcribe(body: String): MockResponse {
        transcriptionBodies += body
        transcribeFailureStatus?.let { return json(it, error("transcription failed", "engine_error", "request_timeout")) }
        val file = Regex(""""file"\s*:\s*"([^"]*)"""").find(body)?.groupValues?.get(1)
        val wav = runCatching { Base64.getDecoder().decode(file) }.getOrNull()
        // Engine answers 400 on `file` for unusable audio (sdk/CONTRACT.md): check for a RIFF/WAVE header.
        if (wav == null || wav.size < 44 || String(wav, 0, 4) != "RIFF" || String(wav, 8, 4) != "WAVE") {
            return json(400, error("file is not a decodable WAV", "invalid_request_error", "invalid_file"))
        }
        return json(200, """{"text":${q(transcript)}}""")
    }

    private fun json(status: Int, body: String) =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private fun error(message: String, type: String, code: String) =
        """{"error":{"message":${q(message)},"type":"$type","code":"$code"}}"""

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
