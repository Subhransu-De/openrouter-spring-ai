package de.subhransu.openrouter.springai.api;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionResponse;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesResult;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ResponsesInputMessage;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCall;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCallOutput;
import de.subhransu.openrouter.springai.api.dto.EmbeddingInput;
import de.subhransu.openrouter.springai.api.dto.EmbeddingsRequest;
import de.subhransu.openrouter.springai.api.dto.EmbeddingsResponse;
import de.subhransu.openrouter.springai.api.dto.ImagesRequest;
import de.subhransu.openrouter.springai.api.dto.ImagesResponse;
import de.subhransu.openrouter.springai.api.dto.ImagesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.BatchDeletion;
import de.subhransu.openrouter.springai.api.dto.BatchRequest;
import de.subhransu.openrouter.springai.api.dto.BatchResponse;
import de.subhransu.openrouter.springai.api.dto.BatchResultsResponse;
import de.subhransu.openrouter.springai.api.dto.BatchesResponse;
import de.subhransu.openrouter.springai.api.dto.CreditsResponse;
import de.subhransu.openrouter.springai.api.dto.GenerationResponse;
import de.subhransu.openrouter.springai.api.dto.JobResponse;
import de.subhransu.openrouter.springai.api.dto.KeyResponse;
import de.subhransu.openrouter.springai.api.dto.ModelEndpointsResponse;
import de.subhransu.openrouter.springai.api.dto.ModelResponse;
import de.subhransu.openrouter.springai.api.dto.ModelsResponse;
import de.subhransu.openrouter.springai.api.dto.RerankRequest;
import de.subhransu.openrouter.springai.api.dto.RerankResponse;
import de.subhransu.openrouter.springai.api.dto.VideosRequest;
import de.subhransu.openrouter.springai.api.dto.DecisionsRequest;
import de.subhransu.openrouter.springai.api.dto.DecisionsResponse;
import de.subhransu.openrouter.springai.api.dto.SpeechRequest;
import de.subhransu.openrouter.springai.api.dto.SpeechResponse;
import de.subhransu.openrouter.springai.api.dto.SpeechStreamEvent;
import de.subhransu.openrouter.springai.api.dto.TranscriptionRequest;
import de.subhransu.openrouter.springai.api.dto.TranscriptionResponse;
import de.subhransu.openrouter.springai.errors.OpenRouterErrorResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Binding metadata for the provider's dynamically serialized wire DTOs.
 *
 * @author Subhransu De
 */
public final class OpenRouterSerializationRuntimeHints implements RuntimeHintsRegistrar {

	@Override
	public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
		// Binding follows typed record components. Object-valued input/content also
		// carries these explicitly listed provider DTOs at runtime.
		new BindingReflectionHintsRegistrar().registerReflectionHints(hints.reflection(), ChatCompletionRequest.class,
				ChatCompletionResponse.class, ChatCompletionChunk.class, ResponsesRequest.class, ResponsesResult.class,
				ResponsesStreamEvent.class, ResponsesInputMessage.class, ResponsesFunctionCall.class,
				ResponsesFunctionCallOutput.class, EmbeddingsRequest.class, EmbeddingInput.class,
				EmbeddingsResponse.class, ImagesRequest.class, ImagesResponse.class, ImagesStreamEvent.class,
				ContentPart.class, SpeechRequest.class, SpeechResponse.class, SpeechStreamEvent.class,
				TranscriptionRequest.class, TranscriptionResponse.class, DecisionsRequest.class,
				DecisionsResponse.class, BatchDeletion.class, BatchRequest.class, BatchResponse.class,
				BatchResultsResponse.class, BatchesResponse.class, CreditsResponse.class, GenerationResponse.class,
				JobResponse.class, KeyResponse.class, ModelEndpointsResponse.class, ModelResponse.class,
				ModelsResponse.class, RerankRequest.class, RerankResponse.class, VideosRequest.class,
				OpenRouterErrorResponse.class);
	}

}
