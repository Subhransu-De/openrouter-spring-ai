package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.EmbeddingsResponse;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.chat.OpenRouterAudioOptions;
import de.subhransu.openrouter.springai.embedding.mapper.OpenRouterEmbeddingResponseMapper;
import de.subhransu.openrouter.springai.errors.OpenRouterDiagnosticSanitizer;
import de.subhransu.openrouter.springai.image.mapper.OpenRouterImageResponseMapper;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingResponse;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

/**
 * Builds response mappers with production defaults for tests so production classes stay
 * free of test-only constructors and overloads.
 */
public final class ResponseMappers {

	private ResponseMappers() {
	}

	public static OpenRouterChatResponseMapper chat() {
		return new OpenRouterChatResponseMapper(OpenRouterDiagnosticSanitizer.keyless());
	}

	public static OpenRouterResponsesResponseMapper responses() {
		return new OpenRouterResponsesResponseMapper(OpenRouterDiagnosticSanitizer.keyless());
	}

	public static OpenRouterResponsesStreamingResponseMapper responsesStreaming() {
		return new OpenRouterResponsesStreamingResponseMapper(new ObjectMapper(),
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_BYTES,
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_CHUNKS,
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_DURATION, OpenRouterDiagnosticSanitizer.keyless());
	}

	public static OpenRouterStreamingResponseMapper chatStreaming() {
		return chatStreaming(OpenRouterStreamingResponseMapper.DEFAULT_MAX_STATE_BYTES,
				OpenRouterStreamingResponseMapper.DEFAULT_MAX_STATE_CHOICES);
	}

	public static OpenRouterStreamingResponseMapper chatStreaming(long maxStateBytes, int maxStateChoices) {
		return new OpenRouterStreamingResponseMapper(maxStateBytes, maxStateChoices,
				OpenRouterDiagnosticSanitizer.keyless());
	}

	public static OpenRouterStreamingToolCallAggregator aggregator() {
		return new OpenRouterStreamingToolCallAggregator(new ObjectMapper(),
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_BYTES,
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_CHUNKS,
				OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_DURATION);
	}

	public static Flux<ChatCompletionChunk> aggregate(OpenRouterStreamingToolCallAggregator aggregator,
			Flux<ChatCompletionChunk> chunks) {
		return aggregator.aggregate(chunks)
			.filter(output -> !output.toolCallDelta())
			.map(OpenRouterStreamingToolCallAggregator.Output::chunk);
	}

	public static Flux<ChatCompletionChunk> aggregate(Flux<ChatCompletionChunk> chunks) {
		return aggregate(aggregator(), chunks);
	}

	public static Flux<ChatResponse> chatStream(Flux<ChatCompletionChunk> chunks) {
		return chatStream(chunks, null);
	}

	public static Flux<ChatResponse> chatStream(Flux<ChatCompletionChunk> chunks,
			@Nullable OpenRouterAudioOptions audioOptions) {
		return chatStreaming().map(chunks, aggregator(), audioOptions);
	}

	public static Flux<ChatResponse> chatStream(OpenRouterStreamingResponseMapper mapper,
			Flux<ChatCompletionChunk> chunks) {
		return mapper.map(chunks, aggregator(), null);
	}

	public static ChatResponse chunk(ChatCompletionChunk chunk) {
		return chatStream(Flux.just(chunk)).blockFirst();
	}

	public static ChatResponse chunk(OpenRouterStreamingResponseMapper mapper, ChatCompletionChunk chunk) {
		return chatStream(mapper, Flux.just(chunk)).blockFirst();
	}

	public static ChatResponse responsesEvent(ResponsesStreamEvent event) {
		return responsesEvent(responsesStreaming(), event);
	}

	public static ChatResponse responsesEvent(OpenRouterResponsesStreamingResponseMapper mapper,
			ResponsesStreamEvent event) {
		return mapper.map(Flux.just(event)).blockFirst();
	}

	public static OpenRouterEmbeddingResponseMapper embedding() {
		return new OpenRouterEmbeddingResponseMapper(OpenRouterDiagnosticSanitizer.keyless());
	}

	public static EmbeddingResponse embed(EmbeddingsResponse response) {
		var data = response.data();
		return embedding().map(response, data == null ? 0 : data.size(), null);
	}

	public static OpenRouterImageResponseMapper image() {
		return new OpenRouterImageResponseMapper(OpenRouterDiagnosticSanitizer.keyless());
	}

}
