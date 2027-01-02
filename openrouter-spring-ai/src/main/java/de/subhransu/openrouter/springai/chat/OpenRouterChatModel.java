package de.subhransu.openrouter.springai.chat;

import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;
import tools.jackson.databind.ObjectMapper;
import de.subhransu.openrouter.springai.api.OpenRouterApi;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterChatRequestMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterChatResponseMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterResponsesRequestMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterResponsesResponseMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterResponsesStreamingResponseMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterStreamingResponseMapper;
import de.subhransu.openrouter.springai.chat.mapper.OpenRouterStreamingToolCallAggregator;
import de.subhransu.openrouter.springai.errors.OpenRouterDiagnosticSanitizer;
import de.subhransu.openrouter.springai.internal.Retries;
import de.subhransu.openrouter.springai.internal.StreamRetries;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationConvention;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.retry.RetryUtils;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;

/**
 * OpenRouter {@link ChatModel}.
 *
 * <p>
 * Following Spring AI 2.0, this model does not execute tools itself: tool definitions
 * from the request options are advertised to the provider, and responses carrying tool
 * calls are returned to the caller as-is. The tool-execution loop lives in
 * {@code ToolCallingAdvisor}, registered on a {@code ChatClient}, which drives both
 * {@link #call(Prompt)} and {@link #stream(Prompt)}.
 *
 * @author Subhransu De
 */
public class OpenRouterChatModel implements ChatModel {

	private static final ChatModelObservationConvention DEFAULT_OBSERVATION_CONVENTION = new DefaultChatModelObservationConvention();

	private static final String PROVIDER_NAME = "openrouter";

	private final OpenRouterApi openRouterApi;

	private final OpenRouterChatOptions defaultOptions;

	private final ToolCallingManager toolCallingManager;

	private final RetryTemplate retryTemplate;

	private final ObservationRegistry observationRegistry;

	private ChatModelObservationConvention observationConvention = DEFAULT_OBSERVATION_CONVENTION;

	private final OpenRouterChatRequestMapper requestMapper;

	private final OpenRouterChatResponseMapper responseMapper;

	private final OpenRouterStreamingResponseMapper streamingResponseMapper;

	private final OpenRouterStreamingToolCallAggregator streamingToolCallAggregator;

	private final OpenRouterResponsesRequestMapper responsesRequestMapper;

	private final OpenRouterResponsesResponseMapper responsesResponseMapper;

	private final OpenRouterResponsesStreamingResponseMapper responsesStreamingResponseMapper;

	private OpenRouterChatModel(Builder builder) {
		Assert.notNull(builder.openRouterApi, "OpenRouterApi must not be null");
		this.openRouterApi = builder.openRouterApi;
		this.defaultOptions = builder.defaultOptions != null ? builder.defaultOptions.mutate().build()
				: OpenRouterChatOptions.builder().build();
		this.retryTemplate = builder.retryTemplate != null ? builder.retryTemplate : RetryUtils.DEFAULT_RETRY_TEMPLATE;
		this.observationRegistry = builder.observationRegistry != null ? builder.observationRegistry
				: ObservationRegistry.NOOP;
		this.toolCallingManager = builder.toolCallingManager != null ? builder.toolCallingManager
				: ToolCallingManager.builder().observationRegistry(this.observationRegistry).build();
		ObjectMapper objectMapper = builder.objectMapper != null ? builder.objectMapper : new ObjectMapper();
		OpenRouterDiagnosticSanitizer sanitizer = OpenRouterApi.diagnosticSanitizer(this.openRouterApi);
		this.requestMapper = new OpenRouterChatRequestMapper(objectMapper);
		this.responseMapper = new OpenRouterChatResponseMapper(sanitizer);
		this.streamingResponseMapper = new OpenRouterStreamingResponseMapper(builder.streamingStateMaxBytes,
				builder.streamingStateMaxChoices, sanitizer);
		this.streamingToolCallAggregator = new OpenRouterStreamingToolCallAggregator(objectMapper,
				builder.toolCallAggregationMaxBytes, builder.toolCallAggregationMaxChunks,
				builder.toolCallAggregationMaxDuration);
		this.responsesRequestMapper = new OpenRouterResponsesRequestMapper(objectMapper);
		this.responsesResponseMapper = new OpenRouterResponsesResponseMapper(sanitizer);
		long responsesMaxBytes = builder.responsesStreamMaxBytes != null ? builder.responsesStreamMaxBytes
				: builder.toolCallAggregationMaxBytes;
		int responsesMaxChunks = builder.responsesStreamMaxChunks != null ? builder.responsesStreamMaxChunks
				: builder.toolCallAggregationMaxChunks;
		Duration responsesMaxDuration = builder.responsesStreamMaxDuration != null ? builder.responsesStreamMaxDuration
				: builder.toolCallAggregationMaxDuration;
		this.responsesStreamingResponseMapper = new OpenRouterResponsesStreamingResponseMapper(objectMapper,
				responsesMaxBytes, responsesMaxChunks, responsesMaxDuration, sanitizer);
	}

	@Override
	public ChatResponse call(Prompt prompt) {
		RequestOptions requestOptions = requestOptions(prompt);
		ChatModelObservationContext observationContext = ChatModelObservationContext.builder()
			.prompt(requestOptions.prompt())
			.provider(PROVIDER_NAME)
			.build();
		return ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
			.observation(this.observationConvention, DEFAULT_OBSERVATION_CONVENTION, () -> observationContext,
					this.observationRegistry)
			.observe(() -> {
				OpenRouterChatOptions options = requestOptions.require();
				ChatResponse response = switch (resolveRequestMode(options)) {
					case CHAT_COMPLETIONS -> callChatCompletions(prompt, options);
					case RESPONSES -> callResponses(prompt, options);
				};
				observationContext.setResponse(response);
				return response;
			});
	}

	@Override
	public Flux<ChatResponse> stream(Prompt prompt) {
		return Flux.deferContextual(contextView -> {
			RequestOptions requestOptions = requestOptions(prompt);
			ChatModelObservationContext observationContext = ChatModelObservationContext.builder()
				.prompt(requestOptions.prompt())
				.provider(PROVIDER_NAME)
				.streaming(true)
				.build();
			Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION.observation(
					this.observationConvention, DEFAULT_OBSERVATION_CONVENTION, () -> observationContext,
					this.observationRegistry);
			Observation parentObservation = contextView.getOrDefault(ObservationThreadLocalAccessor.KEY, null);
			observation.parentObservation(parentObservation);
			// Open the parent's scope while starting so tracing derives the span parent
			// from the reactive context instead of whatever scope is on this thread.
			try (Observation.Scope ignored = parentObservation != null ? parentObservation.openScope()
					: Observation.Scope.NOOP) {
				observation.start();
			}
			Flux<ChatResponse> responses = Flux.defer(() -> {
				OpenRouterChatOptions options = requestOptions.require();
				return switch (resolveRequestMode(options)) {
					case CHAT_COMPLETIONS -> {
						ChatCompletionRequest request = buildChatCompletionsRequest(prompt, options, true);
						Map<String, String> headers = options.getCustomHeaders();
						Flux<ChatCompletionChunk> chunks = CollectionUtils.isEmpty(headers)
								? this.openRouterApi.chatCompletionStream(request)
								: this.openRouterApi.chatCompletionStream(request, headers);
						yield this.streamingResponseMapper.map(StreamRetries.stream(chunks, this.retryTemplate),
								this.streamingToolCallAggregator, options.getAudio());
					}
					case RESPONSES -> {
						ResponsesRequest request = this.responsesRequestMapper.map(prompt.getInstructions(), options,
								true, resolveToolDefinitions(options));
						Map<String, String> headers = options.getCustomHeaders();
						Flux<ResponsesStreamEvent> events = CollectionUtils.isEmpty(headers)
								? this.openRouterApi.responsesStream(request)
								: this.openRouterApi.responsesStream(request, headers);
						yield this.responsesStreamingResponseMapper
							.map(StreamRetries.stream(events, this.retryTemplate));
					}
				};
			});
			Flux<ChatResponse> observed = responses.doOnError(observation::error)
				.doFinally(signal -> observation.stop())
				.contextWrite(ctx -> ctx.put(ObservationThreadLocalAccessor.KEY, observation));
			if (observation.isNoop() && this.observationRegistry.isNoop()) {
				return observed;
			}
			OpenRouterChatObservationAggregator aggregator = new OpenRouterChatObservationAggregator();
			return observed.doOnNext(aggregator::add)
				.doOnComplete(() -> observationContext.setResponse(aggregator.response()));
		});
	}

	@Override
	public OpenRouterChatOptions getOptions() {
		return this.defaultOptions.mutate().build();
	}

	public void setObservationConvention(ChatModelObservationConvention observationConvention) {
		Assert.notNull(observationConvention, "observationConvention must not be null");
		this.observationConvention = observationConvention;
	}

	private OpenRouterRequestMode resolveRequestMode(OpenRouterChatOptions options) {
		return options.getRequestMode() != null ? options.getRequestMode() : OpenRouterRequestMode.CHAT_COMPLETIONS;
	}

	private OpenRouterChatOptions buildRequestOptions(@Nullable ChatOptions runtimeOptions) {
		return runtimeOptions == null ? this.defaultOptions.mutate().build()
				: OpenRouterChatOptions.fromOptions(runtimeOptions);
	}

	private RequestOptions requestOptions(Prompt prompt) {
		try {
			OpenRouterChatOptions options = buildRequestOptions(prompt.getOptions());
			return new RequestOptions(new Prompt(prompt.getInstructions(), options), options, null);
		}
		catch (RuntimeException ex) {
			return new RequestOptions(prompt, null, ex);
		}
	}

	// Without custom headers the model keeps calling the one-argument API methods, so an
	// OpenRouterApi subclass that overrides only those still sees every request.
	private ChatResponse callChatCompletions(Prompt prompt, OpenRouterChatOptions options) {
		ChatCompletionRequest request = buildChatCompletionsRequest(prompt, options, false);
		Map<String, String> headers = options.getCustomHeaders();
		return Retries.invoke(this.retryTemplate, () -> this.responseMapper.map(CollectionUtils.isEmpty(headers)
				? this.openRouterApi.chatCompletion(request) : this.openRouterApi.chatCompletion(request, headers)));
	}

	private ChatResponse callResponses(Prompt prompt, OpenRouterChatOptions options) {
		ResponsesRequest request = this.responsesRequestMapper.map(prompt.getInstructions(), options, false,
				resolveToolDefinitions(options));
		Map<String, String> headers = options.getCustomHeaders();
		return Retries.invoke(this.retryTemplate,
				() -> this.responsesResponseMapper.map(CollectionUtils.isEmpty(headers)
						? this.openRouterApi.responses(request) : this.openRouterApi.responses(request, headers)));
	}

	private ChatCompletionRequest buildChatCompletionsRequest(Prompt prompt, OpenRouterChatOptions options,
			boolean stream) {
		return this.requestMapper.map(prompt.getInstructions(), options, stream, resolveToolDefinitions(options));
	}

	private List<ToolDefinition> resolveToolDefinitions(OpenRouterChatOptions options) {
		return !CollectionUtils.isEmpty(options.getToolCallbacks())
				? this.toolCallingManager.resolveToolDefinitions(options) : List.of();
	}

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {

		private @Nullable OpenRouterApi openRouterApi;

		private @Nullable OpenRouterChatOptions defaultOptions;

		private @Nullable ToolCallingManager toolCallingManager;

		private @Nullable RetryTemplate retryTemplate;

		private @Nullable ObservationRegistry observationRegistry;

		private @Nullable ObjectMapper objectMapper;

		private long streamingStateMaxBytes = OpenRouterStreamingResponseMapper.DEFAULT_MAX_STATE_BYTES;

		private int streamingStateMaxChoices = OpenRouterStreamingResponseMapper.DEFAULT_MAX_STATE_CHOICES;

		private long toolCallAggregationMaxBytes = OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_BYTES;

		private int toolCallAggregationMaxChunks = OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_CHUNKS;

		private Duration toolCallAggregationMaxDuration = OpenRouterStreamingToolCallAggregator.DEFAULT_MAX_DURATION;

		private @Nullable Long responsesStreamMaxBytes;

		private @Nullable Integer responsesStreamMaxChunks;

		private @Nullable Duration responsesStreamMaxDuration;

		private Builder() {
		}

		public Builder openRouterApi(OpenRouterApi openRouterApi) {
			this.openRouterApi = openRouterApi;
			return this;
		}

		/**
		 * Set the default options of the model. Options in a request override them.
		 * @param options the default options, or {@code null} for the built-in defaults
		 * @return this builder
		 */
		public Builder options(@Nullable OpenRouterChatOptions options) {
			this.defaultOptions = options;
			return this;
		}

		/**
		 * Set the default options of the model.
		 * @param defaultOptions the default options
		 * @return this builder
		 * @deprecated since 0.2.0 for removal in 1.0.0; use
		 * {@link #options(OpenRouterChatOptions)}, as in Spring AI's own model builders
		 */
		@Deprecated(since = "0.2.0", forRemoval = true)
		public Builder defaultOptions(@Nullable OpenRouterChatOptions defaultOptions) {
			return options(defaultOptions);
		}

		/**
		 * The manager used to resolve tool definitions from the request options. Tool
		 * <em>execution</em> is not handled by this model; register a
		 * {@code ToolCallingAdvisor} on the {@code ChatClient} instead.
		 */
		public Builder toolCallingManager(@Nullable ToolCallingManager toolCallingManager) {
			this.toolCallingManager = toolCallingManager;
			return this;
		}

		public Builder retryTemplate(@Nullable RetryTemplate retryTemplate) {
			this.retryTemplate = retryTemplate;
			return this;
		}

		public Builder observationRegistry(@Nullable ObservationRegistry observationRegistry) {
			this.observationRegistry = observationRegistry;
			return this;
		}

		public Builder objectMapper(@Nullable ObjectMapper objectMapper) {
			this.objectMapper = objectMapper;
			return this;
		}

		/**
		 * Set the per-subscription Chat Completions metadata admission budget in bytes.
		 */
		public Builder streamingStateMaxBytes(long maxBytes) {
			this.streamingStateMaxBytes = maxBytes;
			return this;
		}

		/** Set the maximum number of simultaneously active Chat Completions choices. */
		public Builder streamingStateMaxChoices(int maxChoices) {
			this.streamingStateMaxChoices = maxChoices;
			return this;
		}

		public Builder toolCallAggregationMaxBytes(long maxBytes) {
			this.toolCallAggregationMaxBytes = maxBytes;
			return this;
		}

		public Builder toolCallAggregationMaxChunks(int maxChunks) {
			this.toolCallAggregationMaxChunks = maxChunks;
			return this;
		}

		public Builder toolCallAggregationMaxDuration(Duration maxDuration) {
			this.toolCallAggregationMaxDuration = maxDuration;
			return this;
		}

		/**
		 * Set the cumulative serialized event byte budget for a Responses stream. When
		 * unset, falls back to {@link #toolCallAggregationMaxBytes(long)}.
		 */
		public Builder responsesStreamMaxBytes(long maxBytes) {
			this.responsesStreamMaxBytes = maxBytes;
			return this;
		}

		/**
		 * Set the maximum number of events or output items for a Responses stream. When
		 * unset, falls back to {@link #toolCallAggregationMaxChunks(int)}.
		 */
		public Builder responsesStreamMaxChunks(int maxChunks) {
			this.responsesStreamMaxChunks = maxChunks;
			return this;
		}

		/**
		 * Set the maximum duration a Responses stream may stay open after its first
		 * stateful event. When unset, falls back to
		 * {@link #toolCallAggregationMaxDuration(Duration)}.
		 */
		public Builder responsesStreamMaxDuration(Duration maxDuration) {
			this.responsesStreamMaxDuration = maxDuration;
			return this;
		}

		public OpenRouterChatModel build() {
			return new OpenRouterChatModel(this);
		}

	}

	private record RequestOptions(Prompt prompt, @Nullable OpenRouterChatOptions options,
			@Nullable RuntimeException failure) {

		private OpenRouterChatOptions require() {
			if (this.failure != null) {
				throw this.failure;
			}
			return Objects.requireNonNull(this.options);
		}

	}

}
