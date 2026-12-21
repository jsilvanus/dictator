package fi.italeino.aidos.dictator.data

import com.dictator.core.data.ai.AiChatMessage
import com.dictator.core.data.ai.AiChatRequest
import com.dictator.core.data.ai.AiInlineRequest
import com.dictator.core.data.ai.AiStreamChunk
import fi.italeino.aidos.dictator.data.ai.AidosProvider
import fi.italeino.aidos.dictator.data.dictation.AidosTranscriber
import fi.italeino.aidos.dictator.testutil.FakeAidosEngine
import fi.italeino.aidos.sdk.client.AidosEngineClientFactory
import fi.italeino.aidos.sdk.client.EngineAvailability
import fi.italeino.aidos.sdk.client.EngineCapabilities
import fi.italeino.aidos.sdk.client.EngineModel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Dictator's Aidos integration against a fake Engine that speaks API v1 over real loopback HTTP,
 * through the real SDK client (sdk/CONTRACT.md). What this proves: Dictator sends what the contract
 * says and copes with what Engine can answer. What it cannot prove: the Binder handshake, the
 * approval notification and the microphone; those are covered by docs/AIDOS_PAIR_TEST.md on a phone.
 */
class AidosEnginePairTest {
    private val engines = mutableListOf<FakeAidosEngine>()
    private val connections = mutableListOf<AidosEngineConnection>()

    private fun engine(block: FakeAidosEngine.() -> Unit = {}) = FakeAidosEngine().apply(block).also { engines += it }

    private fun connection(engine: FakeAidosEngine) =
        AidosEngineConnection(AidosEngineClientFactory.create(engine.handshakeSource)).also { connections += it }

    @After
    fun tearDown() {
        connections.forEach { runCatching { it.client.close() } }
        engines.forEach { it.stop() }
    }

    // --- Handshake and availability --------------------------------------------------------

    @Test
    fun `approved handshake makes Engine available and lists its models`() = runBlocking {
        val conn = connection(engine())
        assertEquals(EngineAvailability.Available, conn.connect())
        assertEquals(listOf("llm", "stt"), conn.client.capabilities().models.map { it.kind })
    }

    @Test
    fun `pending then approved - connect again after the user approves`() = runBlocking {
        val engine = engine { trust = FakeAidosEngine.Trust.PENDING }
        val conn = connection(engine)
        assertEquals(EngineAvailability.PendingApproval, conn.connect())
        assertTrue(AidosEngineConnection.explain(conn.availability.value).contains("Approve Dictator"))
        engine.trust = FakeAidosEngine.Trust.APPROVED
        assertEquals(EngineAvailability.Available, conn.connect())
    }

    @Test
    fun `denied is reported with the allow-it message`() = runBlocking {
        val conn = connection(engine { trust = FakeAidosEngine.Trust.DENIED })
        assertEquals(EngineAvailability.Denied, conn.connect())
        assertTrue(AidosEngineConnection.explain(conn.availability.value).contains("denied"))
    }

    // --- Chat through AidosProvider ----------------------------------------------------------

    @Test
    fun `askInline sends a bearer-authenticated chat request and returns the reply`() = runBlocking {
        val engine = engine()
        val answer = AidosProvider(connection(engine)).askInline(AiInlineRequest(prompt = "Käännä", context = "Be brief"))
        assertEquals("Hei maailma", answer.content)
        assertEquals(3, answer.usage?.inputTokens)
        assertEquals(4, answer.usage?.outputTokens)
        assertTrue(engine.requests.contains("POST /v1/chat/completions"))
        // Locality: Dictator sends no header, so Engine holds it to local_only (D47) — never wider.
        assertTrue(engine.headers.none { "x-aidos-locality" in it && it["x-aidos-locality"] != "local_only" })
        val body = engine.chatBodies.single()
        assertTrue(body, body.contains("\"model\":\"aidos:chat\""))
        assertTrue(body, body.indexOf("\"system\"") in 0 until body.indexOf("\"user\""))
    }

    @Test
    fun `chat streams SSE deltas in order and completes`() = runBlocking {
        val engine = engine()
        val out = AidosProvider(connection(engine)).chat(AiChatRequest(listOf(AiChatMessage("user", "hi")))).toList()
        assertEquals(
            listOf<AiStreamChunk>(AiStreamChunk.Delta("Hei"), AiStreamChunk.Delta(" maail"), AiStreamChunk.Delta("ma"), AiStreamChunk.Complete),
            out
        )
        assertTrue(engine.chatBodies.single().contains("\"stream\":true"))
    }

    @Test
    fun `a rotated token is recovered by one silent re-handshake`() = runBlocking {
        val engine = engine()
        val conn = connection(engine)
        val provider = AidosProvider(conn)
        assertEquals("Hei maailma", provider.askInline(AiInlineRequest(prompt = "a")).content)
        val before = engine.handshakes.get()
        engine.rotateToken() // Engine restarted: the cached token is stale and now gets 401.
        assertEquals("Hei maailma", provider.askInline(AiInlineRequest(prompt = "b")).content)
        assertTrue("expected a re-handshake", engine.handshakes.get() > before)
    }

    @Test
    fun `engine error is surfaced as an actionable chunk, not a silent success`() = runBlocking {
        val engine = engine { chatFailure = 503 to "Not enough memory to load the model" }
        val out = AidosProvider(connection(engine)).chat(AiChatRequest(listOf(AiChatMessage("user", "hi")))).toList()
        assertTrue(out.single() is AiStreamChunk.Error)
    }

    @Test
    fun `engine without a language model is reported and no chat request is sent`() = runBlocking {
        val engine = engine { models = listOf(EngineModel("whisper-1", "stt")) }
        try {
            AidosProvider(connection(engine)).askInline(AiInlineRequest(prompt = "p"))
            fail("expected an exception")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("no language model"))
        }
        assertTrue(engine.chatBodies.isEmpty())
    }

    @Test
    fun `pending approval stops chat before any request`() = runBlocking {
        val engine = engine { trust = FakeAidosEngine.Trust.PENDING }
        val out = AidosProvider(connection(engine)).chat(AiChatRequest(listOf(AiChatMessage("user", "hi")))).toList()
        assertTrue((out.single() as AiStreamChunk.Error).error.contains("Approve Dictator"))
        assertTrue(engine.requests.isEmpty())
    }

    // --- Dictation through AidosTranscriber (the microphone-free half of AidosSpeechEngine) ---

    private val oneSecondOfSilence = ShortArray(16_000)

    @Test
    fun `transcriber picks the stt model and returns Engine's text`() = runBlocking {
        val engine = engine()
        val transcriber = AidosTranscriber(connection(engine).also { it.connect() })
        val model = transcriber.pickModel()
        assertEquals("whisper-1", model)
        assertEquals("tämä on testi", transcriber.transcribe(oneSecondOfSilence, 16_000, "fi-FI", model!!))
        val body = engine.transcriptionBodies.single()
        assertTrue(body, body.contains("\"model\":\"whisper-1\""))
        assertTrue(body, body.contains("\"language\":\"fi\"")) // "fi-FI" is cut to the ISO 639-1 code
    }

    @Test
    fun `preferred stt model wins when Engine has it, otherwise the first one`() = runBlocking {
        val engine = engine { models = listOf(EngineModel("whisper-tiny", "stt"), EngineModel("whisper-small", "stt")) }
        val conn = connection(engine).also { it.connect() }
        assertEquals("whisper-small", AidosTranscriber(conn) { "whisper-small" }.pickModel())
        assertEquals("whisper-tiny", AidosTranscriber(conn) { "whisper-gone" }.pickModel())
        assertEquals("whisper-tiny", AidosTranscriber(conn) { "" }.pickModel())
    }

    @Test
    fun `no stt model installed`() = runBlocking {
        val engine = engine { models = listOf(EngineModel("llm-1", "llm")) }
        assertNull(AidosTranscriber(connection(engine).also { it.connect() }).pickModel())
    }

    @Test
    fun `a failed transcription is null so the engine can tell the user`() = runBlocking {
        val engine = engine { transcribeFailureStatus = 500 }
        val transcriber = AidosTranscriber(connection(engine).also { it.connect() })
        assertNull(transcriber.transcribe(oneSecondOfSilence, 16_000, "en", "whisper-1"))
    }

    @Test
    fun `transcription survives a rotated token`() = runBlocking {
        val engine = engine()
        val transcriber = AidosTranscriber(connection(engine).also { it.connect() })
        engine.rotateToken()
        assertEquals("tämä on testi", transcriber.transcribe(oneSecondOfSilence, 16_000, "fi", "whisper-1"))
    }
}
