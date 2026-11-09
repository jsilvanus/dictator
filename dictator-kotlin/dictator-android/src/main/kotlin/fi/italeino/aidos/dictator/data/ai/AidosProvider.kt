package fi.italeino.aidos.dictator.data.ai

import fi.italeino.aidos.dictator.data.AidosEngineConnection
import com.dictator.core.data.ai.AiChatRequest
import com.dictator.core.data.ai.AiInlineRequest
import com.dictator.core.data.ai.AiResponse
import com.dictator.core.data.ai.AiStreamChunk
import com.dictator.core.data.ai.AiUsage
import com.dictator.core.data.ai.BaseAiProvider
import com.dictator.core.data.ai.ModelProvider
import fi.italeino.aidos.sdk.client.ChatCompletionRequest
import fi.italeino.aidos.sdk.client.ChatMessage
import fi.italeino.aidos.sdk.client.EngineApiException
import fi.italeino.aidos.sdk.client.EngineAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * On-device AI through Aidos Engine (docs/AIDOS_SDK_INTEGRATION_PLAN.md, D1; RFC-0105 Phase 2).
 * Implements dictator-core's [com.dictator.core.data.ai.AiProvider] on top of the Aidos SDK, which
 * dictator-core cannot depend on (the SDK is Android-only).
 *
 * Defaults its chat model id to [VIRTUAL_CHAT_MODEL_ID] (`aidos:chat`) so Engine resolves the
 * virtual model across trusted peers/groups or local fallback under the caller's locality policy
 * (RFC-0105 Phase 2), while dictation (`AidosSpeechEngine`) stays `local_only`.
 *
 * @param preferredModel Engine model id, or blank to use [VIRTUAL_CHAT_MODEL_ID] (`aidos:chat`).
 */
class AidosProvider(
    private val connection: AidosEngineConnection,
    private val preferredModel: String = "",
    temperature: Double = 0.7,
    maxTokens: Int = 2048
) : BaseAiProvider(preferredModel.ifBlank { VIRTUAL_CHAT_MODEL_ID }, temperature, maxTokens) {

    override fun isConfigured(): Boolean = true

    override fun getProviderType(): ModelProvider = ModelProvider.AIDOS

    private suspend fun requireEngine(): String = withContext(Dispatchers.IO) {
        val availability = connection.ensureAvailable()
        if (availability != EngineAvailability.Available) {
            throw IllegalStateException(AidosEngineConnection.explain(availability))
        }
        if (preferredModel.isNotBlank()) return@withContext preferredModel
        val hasLlm = connection.client.capabilities().models.any { it.kind == "llm" || it.id == VIRTUAL_CHAT_MODEL_ID }
        if (!hasLlm) {
            throw IllegalStateException("Aidos Engine has no language model installed. Add one in Aidos Engine.")
        }
        return@withContext VIRTUAL_CHAT_MODEL_ID
    }

    override suspend fun askInline(request: AiInlineRequest): AiResponse = withContext(Dispatchers.IO) {
        val modelId = requireEngine()
        val (temp, tokens) = mergeRequestParams(request)
        val messages = buildList {
            request.context?.takeIf { it.isNotBlank() }?.let { add(ChatMessage("system", it)) }
            add(ChatMessage("user", request.prompt))
        }
        val response = connection.client.chatCompletion(
            ChatCompletionRequest(model = modelId, messages = messages, temperature = temp.toFloat(), max_tokens = tokens)
        ) ?: throw IllegalStateException(
            connection.client.lastError?.userActionableMessage() ?: "Aidos Engine did not return a response."
        )
        val text = response.choices.firstOrNull()?.message?.content.orEmpty()
        AiResponse(
            content = text,
            stopReason = response.choices.firstOrNull()?.finish_reason,
            usage = AiUsage(response.usage.prompt_tokens, response.usage.completion_tokens)
        )
    }

    override fun chat(request: AiChatRequest): Flow<AiStreamChunk> = flow {
        val modelId = try {
            requireEngine()
        } catch (e: IllegalStateException) {
            emit(AiStreamChunk.Error(e.message ?: "Aidos Engine unavailable"))
            return@flow
        }
        val messages = buildList {
            request.systemPrompt?.takeIf { it.isNotBlank() }?.let { add(ChatMessage("system", it)) }
            request.messages.forEach { add(ChatMessage(it.role, it.content)) }
        }
        var produced = false
        try {
            connection.client.streamChatCompletion(
                ChatCompletionRequest(
                    model = modelId,
                    messages = messages,
                    temperature = (request.temperature ?: temperature).toFloat(),
                    max_tokens = request.maxTokens ?: maxTokens,
                    stream = true
                )
            ).collect { chunk ->
                chunk.choices.firstOrNull()?.delta?.content?.takeIf { it.isNotEmpty() }?.let {
                    produced = true
                    emit(AiStreamChunk.Delta(it))
                }
            }
        } catch (e: Exception) {
            val msg = (e as? EngineApiException)?.error?.userActionableMessage()
                ?: connection.client.lastError?.userActionableMessage()
                ?: e.message
                ?: "Aidos Engine inference failed"
            emit(AiStreamChunk.Error(msg))
            return@flow
        }
        if (produced) {
            emit(AiStreamChunk.Complete)
        } else {
            val err = connection.client.lastError
            emit(AiStreamChunk.Error(err?.userActionableMessage() ?: "Aidos Engine returned no output."))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        const val VIRTUAL_CHAT_MODEL_ID = "aidos:chat"
    }
}
