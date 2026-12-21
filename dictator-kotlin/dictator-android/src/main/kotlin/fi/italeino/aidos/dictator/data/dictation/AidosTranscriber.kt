package fi.italeino.aidos.dictator.data.dictation

import fi.italeino.aidos.dictator.data.AidosEngineConnection
import fi.italeino.aidos.sdk.client.TranscriptionRequest
import java.util.Base64

/**
 * The Engine-facing half of [AidosSpeechEngine]: picks the speech model and turns one recorded
 * utterance into text. Split out of the engine so it runs without a microphone, which is what lets
 * the pair test drive it against a fake Engine (docs/AIDOS_PAIR_TEST.md).
 */
class AidosTranscriber(
    private val connection: AidosEngineConnection,
    private val preferredModel: () -> String? = { null }
) {
    /** The STT model to use: the user's choice when Engine has it, else Engine's first; null if none. */
    suspend fun pickModel(): String? {
        val sttModels = connection.client.capabilities().models.filter { it.kind == "stt" }
        val preferred = preferredModel()?.takeIf { it.isNotBlank() }
        return if (preferred != null && sttModels.any { it.id == preferred }) preferred else sttModels.firstOrNull()?.id
    }

    /** Text of one utterance (possibly empty), or null when Engine could not transcribe it. */
    suspend fun transcribe(pcm: ShortArray, sampleRate: Int, language: String, model: String): String? {
        val wav = Base64.getEncoder().encodeToString(WavEncoder.encode(pcm, sampleRate))
        val response = connection.client.transcribe(
            TranscriptionRequest(file = wav, model = model, language = language.substringBefore('-'))
        )
        return response?.text?.trim()
    }
}
