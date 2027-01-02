package de.subhransu.openrouter.springai.autoconfigure;

import org.jspecify.annotations.Nullable;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterAudioOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterPromptCacheOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterProviderPreferences;
import de.subhransu.openrouter.springai.chat.OpenRouterReasoningOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterResponseFormat;
import de.subhransu.openrouter.springai.chat.OpenRouterServerTool;
import de.subhransu.openrouter.springai.chat.OpenRouterServiceTier;
import de.subhransu.openrouter.springai.chat.OpenRouterTrace;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.util.unit.DataSize;

// Boot binds each key through a getter and a setter. The class total is the sum of those
// one-path accessors, and splitting the class would change the property names.
@SuppressWarnings("PMD.CyclomaticComplexity")
@ConfigurationProperties(OpenRouterChatProperties.CONFIG_PREFIX)
public class OpenRouterChatProperties {

	public static final String CONFIG_PREFIX = "spring.ai.openrouter.chat";

	/**
	 * Model id in vendor/model form, such as openai/gpt-oss-120b.
	 */
	private @Nullable String model;

	/**
	 * Comma-separated list of fallback model ids that OpenRouter tries after the primary
	 * model.
	 */
	private @Nullable List<String> models;

	/**
	 * Wire protocol used for chat requests. Chat Completions is the supported default;
	 * Responses is an experimental, explicitly selected compatibility mode.
	 */
	private @Nullable OpenRouterRequestMode requestMode = OpenRouterRequestMode.CHAT_COMPLETIONS;

	/**
	 * Sampling temperature.
	 */
	private @Nullable Double temperature;

	/**
	 * Nucleus sampling probability mass.
	 */
	private @Nullable Double topP;

	/**
	 * Number of most likely tokens to sample from.
	 */
	private @Nullable Integer topK;

	/**
	 * Maximum number of tokens to generate, sent as max_tokens.
	 */
	private @Nullable Integer maxTokens;

	/**
	 * Maximum number of completion tokens, sent as max_completion_tokens. Responses mode
	 * sends one limit and uses this one when max-tokens is also set.
	 */
	private @Nullable Integer maxCompletionTokens;

	/**
	 * Comma-separated list of stop sequences.
	 */
	private @Nullable List<String> stop;

	/**
	 * Seed for repeatable sampling, where the upstream provider supports it.
	 */
	private @Nullable Integer seed;

	/**
	 * Penalty for tokens that already appear in the text.
	 */
	private @Nullable Double presencePenalty;

	/**
	 * Penalty that grows with how often a token already appears in the text.
	 */
	private @Nullable Double frequencyPenalty;

	/**
	 * End-user identifier forwarded to OpenRouter.
	 */
	private @Nullable String user;

	/**
	 * Default session id that groups related requests, sent as session_id. OpenRouter
	 * routes a session to one provider. At most 256 characters.
	 */
	private @Nullable String sessionId;

	/**
	 * Observability metadata sent as trace. A request trace replaces it as a whole.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterTrace trace;

	/**
	 * Whether to return the log probability of each output token, sent as logprobs. Chat
	 * Completions only.
	 */
	private @Nullable Boolean logprobs;

	/**
	 * Number of most likely alternatives, from 0 to 20, returned for each output token,
	 * sent as top_logprobs. Chat Completions also requires logprobs=true.
	 */
	private @Nullable Integer topLogprobs;

	/**
	 * Bias from -100 to 100 added to the logits of tokens, keyed by token id, sent as
	 * logit_bias. Chat Completions only. A request map replaces this map.
	 */
	private @Nullable Map<String, Integer> logitBias;

	/**
	 * Response length and detail: low, medium, high, xhigh or max, sent as verbosity, or
	 * as text.verbosity in Responses mode.
	 */
	private @Nullable String verbosity;

	/**
	 * Key that groups requests sharing a prompt prefix for provider caching, sent as
	 * prompt_cache_key.
	 */
	private @Nullable String promptCacheKey;

	/**
	 * Request-level prompt-cache controls for OpenAI models with explicit prompt caching,
	 * sent as prompt_cache_options.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterPromptCacheOptions promptCacheOptions;

	/**
	 * Explicit output format. When output-schema is also set, output-schema is sent and a
	 * warning is logged.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterResponseFormat responseFormat;

	/**
	 * Portable JSON schema document. Leaves strict unset and uses the name response.
	 * Takes precedence over response-format.
	 */
	private @Nullable String outputSchema;

	/**
	 * OpenRouter request fields without a typed option, added at the request root. A
	 * field that has a typed option is rejected. Boot binds a list here as a map keyed by
	 * index, so set fields that contain lists, such as plugins, in Java.
	 */
	private @Nullable Map<String, @Nullable Object> extraBody;

	/**
	 * Provider routing fields without a typed option, such as only, zdr or options, added
	 * inside the provider object.
	 */
	private @Nullable Map<String, @Nullable Object> providerExtraBody;

	/**
	 * HTTP headers sent with every chat request. Request headers are merged into them by
	 * name. Authorization, Content-Type, Accept and the attribution headers are rejected.
	 */
	private @Nullable Map<String, String> customHeaders;

	/**
	 * Whether to request strict schemas for all function tools. Unset keeps the provider
	 * default.
	 */
	private @Nullable Boolean toolStrict;

	/**
	 * Whether the model may request several tool calls in one response.
	 */
	private @Nullable Boolean parallelToolCalls;

	/**
	 * Tool choice: auto, none or required. Without tools, auto and none are left out and
	 * required is rejected.
	 */
	private @Nullable String toolChoice;

	/**
	 * Tools that OpenRouter runs itself, such as openrouter:web_search, each with a type
	 * and optional parameters. Boot binds a list inside parameters as a map keyed by
	 * index, so set such a parameter in Java.
	 */
	private @Nullable List<OpenRouterServerTool> serverTools;

	/**
	 * Penalty applied to repeated tokens.
	 */
	private @Nullable Double repetitionPenalty;

	/**
	 * Minimum token probability, relative to the most likely token.
	 */
	private @Nullable Double minP;

	/**
	 * Top-a sampling threshold, relative to the probability of the most likely token.
	 */
	private @Nullable Double topA;

	/**
	 * OpenRouter routing strategy for the models list, sent as route.
	 */
	private @Nullable String route;

	/**
	 * Whether to ask OpenRouter for usage and cost in Chat Completions calls and streams.
	 * Responses mode rejects it.
	 */
	private @Nullable Boolean includeUsage;

	/**
	 * Comma-separated list of output modalities: text, image or audio. Values are
	 * lower-cased.
	 */
	private @Nullable List<String> modalities;

	/**
	 * Audio output voice and format. Streaming Chat Completions only.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterAudioOptions audio;

	/**
	 * Model-specific image generation settings, sent as image_config whenever set. Set
	 * modalities to include image for image output.
	 */
	private @Nullable Map<String, @Nullable Object> imageConfig;

	/**
	 * Service tier requested from the upstream provider.
	 */
	private @Nullable OpenRouterServiceTier serviceTier;

	/**
	 * Key-value metadata attached to the request.
	 */
	private @Nullable Map<String, @Nullable Object> metadata;

	/**
	 * Provider routing preferences.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterProviderPreferences provider;

	/**
	 * Reasoning settings for models that support reasoning.
	 */
	@NestedConfigurationProperty
	private @Nullable OpenRouterReasoningOptions reasoning;

	/**
	 * Per-stream state limits for Chat Completions streams.
	 */
	private StreamingState streamingState = new StreamingState();

	/**
	 * Limits for assembling streamed tool calls. Responses streams also inherit these
	 * limits when the corresponding {@code responses-stream} setting is unset.
	 */
	private ToolCallAggregation toolCallAggregation = new ToolCallAggregation();

	/**
	 * Per-stream cumulative limits for Responses streams. Unset fields inherit from
	 * {@code tool-call-aggregation}.
	 */
	private ResponsesStream responsesStream = new ResponsesStream();

	/**
	 * Whether to allow a custom tool calling manager whose provider-visible failure
	 * policy cannot be verified. Enabling this makes the application responsible for
	 * redacting failure results.
	 */
	private boolean allowUnsafeToolFailureResults;

	public OpenRouterChatOptions toOptions() {
		return OpenRouterChatOptions.builder()
			.model(this.model)
			.models(this.models)
			.requestMode(this.requestMode)
			.temperature(this.temperature)
			.topP(this.topP)
			.topK(this.topK)
			.maxTokens(this.maxTokens)
			.maxCompletionTokens(this.maxCompletionTokens)
			.stopSequences(this.stop)
			.seed(this.seed)
			.presencePenalty(this.presencePenalty)
			.frequencyPenalty(this.frequencyPenalty)
			.user(this.user)
			.sessionId(this.sessionId)
			.trace(this.trace)
			.logprobs(this.logprobs)
			.topLogprobs(this.topLogprobs)
			.logitBias(this.logitBias)
			.verbosity(this.verbosity)
			.promptCacheKey(this.promptCacheKey)
			.promptCacheOptions(this.promptCacheOptions)
			.responseFormat(this.responseFormat)
			.outputSchema(this.outputSchema)
			.extraBody(this.extraBody)
			.providerExtraBody(this.providerExtraBody)
			.customHeaders(firstHeaderWins(this.customHeaders))
			.toolStrict(this.toolStrict)
			.parallelToolCalls(this.parallelToolCalls)
			.toolChoice(this.toolChoice)
			.serverTools(this.serverTools)
			.repetitionPenalty(this.repetitionPenalty)
			.minP(this.minP)
			.topA(this.topA)
			.route(this.route)
			.includeUsage(this.includeUsage)
			.modalities(this.modalities)
			.audio(this.audio)
			.imageConfig(this.imageConfig)
			.serviceTier(this.serviceTier)
			.metadata(this.metadata)
			.provider(this.provider)
			.reasoning(this.reasoning)
			.build();
	}

	public @Nullable String getModel() {
		return this.model;
	}

	public void setModel(@Nullable String model) {
		this.model = model;
	}

	public @Nullable List<String> getModels() {
		return this.models;
	}

	public void setModels(@Nullable List<String> models) {
		this.models = models;
	}

	public @Nullable OpenRouterRequestMode getRequestMode() {
		return this.requestMode;
	}

	public void setRequestMode(@Nullable OpenRouterRequestMode requestMode) {
		this.requestMode = requestMode;
	}

	public boolean isAllowUnsafeToolFailureResults() {
		return this.allowUnsafeToolFailureResults;
	}

	public void setAllowUnsafeToolFailureResults(boolean allowUnsafeToolFailureResults) {
		this.allowUnsafeToolFailureResults = allowUnsafeToolFailureResults;
	}

	public @Nullable Double getTemperature() {
		return this.temperature;
	}

	public void setTemperature(@Nullable Double temperature) {
		this.temperature = temperature;
	}

	public @Nullable Double getTopP() {
		return this.topP;
	}

	public void setTopP(@Nullable Double topP) {
		this.topP = topP;
	}

	public @Nullable Integer getTopK() {
		return this.topK;
	}

	public void setTopK(@Nullable Integer topK) {
		this.topK = topK;
	}

	public @Nullable Integer getMaxTokens() {
		return this.maxTokens;
	}

	public void setMaxTokens(@Nullable Integer maxTokens) {
		this.maxTokens = maxTokens;
	}

	public @Nullable Integer getMaxCompletionTokens() {
		return this.maxCompletionTokens;
	}

	public void setMaxCompletionTokens(@Nullable Integer maxCompletionTokens) {
		this.maxCompletionTokens = maxCompletionTokens;
	}

	public @Nullable List<String> getStop() {
		return this.stop;
	}

	public void setStop(@Nullable List<String> stop) {
		this.stop = stop;
	}

	public @Nullable Integer getSeed() {
		return this.seed;
	}

	public void setSeed(@Nullable Integer seed) {
		this.seed = seed;
	}

	public @Nullable Double getPresencePenalty() {
		return this.presencePenalty;
	}

	public void setPresencePenalty(@Nullable Double presencePenalty) {
		this.presencePenalty = presencePenalty;
	}

	public @Nullable Double getFrequencyPenalty() {
		return this.frequencyPenalty;
	}

	public void setFrequencyPenalty(@Nullable Double frequencyPenalty) {
		this.frequencyPenalty = frequencyPenalty;
	}

	public @Nullable String getUser() {
		return this.user;
	}

	public void setUser(@Nullable String user) {
		this.user = user;
	}

	public @Nullable String getSessionId() {
		return this.sessionId;
	}

	public void setSessionId(@Nullable String sessionId) {
		this.sessionId = sessionId;
	}

	public @Nullable OpenRouterTrace getTrace() {
		return this.trace;
	}

	public void setTrace(@Nullable OpenRouterTrace trace) {
		this.trace = trace;
	}

	public @Nullable OpenRouterResponseFormat getResponseFormat() {
		return this.responseFormat;
	}

	public void setResponseFormat(@Nullable OpenRouterResponseFormat responseFormat) {
		this.responseFormat = responseFormat;
	}

	public @Nullable Boolean getLogprobs() {
		return this.logprobs;
	}

	public void setLogprobs(@Nullable Boolean logprobs) {
		this.logprobs = logprobs;
	}

	public @Nullable Integer getTopLogprobs() {
		return this.topLogprobs;
	}

	public void setTopLogprobs(@Nullable Integer topLogprobs) {
		this.topLogprobs = topLogprobs;
	}

	public @Nullable Map<String, Integer> getLogitBias() {
		return this.logitBias;
	}

	public void setLogitBias(@Nullable Map<String, Integer> logitBias) {
		this.logitBias = logitBias;
	}

	public @Nullable String getVerbosity() {
		return this.verbosity;
	}

	public void setVerbosity(@Nullable String verbosity) {
		this.verbosity = verbosity;
	}

	public @Nullable String getPromptCacheKey() {
		return this.promptCacheKey;
	}

	public void setPromptCacheKey(@Nullable String promptCacheKey) {
		this.promptCacheKey = promptCacheKey;
	}

	public @Nullable OpenRouterPromptCacheOptions getPromptCacheOptions() {
		return this.promptCacheOptions;
	}

	public void setPromptCacheOptions(@Nullable OpenRouterPromptCacheOptions promptCacheOptions) {
		this.promptCacheOptions = promptCacheOptions;
	}

	public @Nullable Map<String, @Nullable Object> getProviderExtraBody() {
		return this.providerExtraBody;
	}

	public void setProviderExtraBody(@Nullable Map<String, @Nullable Object> providerExtraBody) {
		this.providerExtraBody = providerExtraBody;
	}

	public @Nullable Map<String, @Nullable Object> getExtraBody() {
		return this.extraBody;
	}

	public void setExtraBody(@Nullable Map<String, @Nullable Object> extraBody) {
		this.extraBody = extraBody;
	}

	// Boot binds a higher-priority property source first, so when two sources spell a
	// header name in different cases, the first entry is the one to keep.
	private static @Nullable Map<String, String> firstHeaderWins(@Nullable Map<String, String> headers) {
		if (headers == null) {
			return null;
		}
		Map<String, String> normalized = new LinkedCaseInsensitiveMap<>(headers.size(), Locale.ROOT);
		headers.forEach(normalized::putIfAbsent);
		return normalized;
	}

	public @Nullable Map<String, String> getCustomHeaders() {
		return this.customHeaders;
	}

	public void setCustomHeaders(@Nullable Map<String, String> customHeaders) {
		this.customHeaders = customHeaders;
	}

	public @Nullable String getOutputSchema() {
		return this.outputSchema;
	}

	public void setOutputSchema(@Nullable String outputSchema) {
		this.outputSchema = outputSchema;
	}

	public @Nullable Boolean getToolStrict() {
		return this.toolStrict;
	}

	public void setToolStrict(@Nullable Boolean toolStrict) {
		this.toolStrict = toolStrict;
	}

	public @Nullable Boolean getParallelToolCalls() {
		return this.parallelToolCalls;
	}

	public void setParallelToolCalls(@Nullable Boolean parallelToolCalls) {
		this.parallelToolCalls = parallelToolCalls;
	}

	public @Nullable String getToolChoice() {
		return this.toolChoice;
	}

	public void setToolChoice(@Nullable String toolChoice) {
		this.toolChoice = toolChoice;
	}

	public @Nullable List<OpenRouterServerTool> getServerTools() {
		return this.serverTools;
	}

	public void setServerTools(@Nullable List<OpenRouterServerTool> serverTools) {
		this.serverTools = serverTools;
	}

	public @Nullable Double getRepetitionPenalty() {
		return this.repetitionPenalty;
	}

	public void setRepetitionPenalty(@Nullable Double repetitionPenalty) {
		this.repetitionPenalty = repetitionPenalty;
	}

	public @Nullable Double getMinP() {
		return this.minP;
	}

	public void setMinP(@Nullable Double minP) {
		this.minP = minP;
	}

	public @Nullable Double getTopA() {
		return this.topA;
	}

	public void setTopA(@Nullable Double topA) {
		this.topA = topA;
	}

	public @Nullable String getRoute() {
		return this.route;
	}

	public void setRoute(@Nullable String route) {
		this.route = route;
	}

	public @Nullable Boolean getIncludeUsage() {
		return this.includeUsage;
	}

	public void setIncludeUsage(@Nullable Boolean includeUsage) {
		this.includeUsage = includeUsage;
	}

	public @Nullable OpenRouterAudioOptions getAudio() {
		return this.audio;
	}

	public void setAudio(@Nullable OpenRouterAudioOptions audio) {
		this.audio = audio;
	}

	public @Nullable List<String> getModalities() {
		return this.modalities;
	}

	public void setModalities(@Nullable List<String> modalities) {
		this.modalities = modalities;
	}

	public @Nullable Map<String, @Nullable Object> getImageConfig() {
		return this.imageConfig;
	}

	public void setImageConfig(@Nullable Map<String, @Nullable Object> imageConfig) {
		this.imageConfig = imageConfig;
	}

	public @Nullable OpenRouterServiceTier getServiceTier() {
		return this.serviceTier;
	}

	public void setServiceTier(@Nullable OpenRouterServiceTier serviceTier) {
		this.serviceTier = serviceTier;
	}

	public @Nullable Map<String, @Nullable Object> getMetadata() {
		return this.metadata;
	}

	public void setMetadata(@Nullable Map<String, @Nullable Object> metadata) {
		this.metadata = metadata;
	}

	public @Nullable OpenRouterProviderPreferences getProvider() {
		return this.provider;
	}

	public void setProvider(@Nullable OpenRouterProviderPreferences provider) {
		this.provider = provider;
	}

	public @Nullable OpenRouterReasoningOptions getReasoning() {
		return this.reasoning;
	}

	public void setReasoning(@Nullable OpenRouterReasoningOptions reasoning) {
		this.reasoning = reasoning;
	}

	public ToolCallAggregation getToolCallAggregation() {
		return this.toolCallAggregation;
	}

	public void setToolCallAggregation(ToolCallAggregation toolCallAggregation) {
		this.toolCallAggregation = toolCallAggregation;
	}

	public ResponsesStream getResponsesStream() {
		return this.responsesStream;
	}

	public void setResponsesStream(ResponsesStream responsesStream) {
		this.responsesStream = responsesStream;
	}

	public StreamingState getStreamingState() {
		return this.streamingState;
	}

	public void setStreamingState(StreamingState streamingState) {
		this.streamingState = streamingState;
	}

	public static class StreamingState {

		/**
		 * Maximum metadata bytes retained per Chat Completions stream. Text deltas do not
		 * count.
		 */
		private DataSize maxSize = DataSize.ofMegabytes(1);

		/**
		 * Maximum number of simultaneously active choices per Chat Completions stream.
		 */
		private int maxChoices = 128;

		public DataSize getMaxSize() {
			return this.maxSize;
		}

		public void setMaxSize(DataSize maxSize) {
			this.maxSize = maxSize;
		}

		public int getMaxChoices() {
			return this.maxChoices;
		}

		public void setMaxChoices(int maxChoices) {
			this.maxChoices = maxChoices;
		}

	}

	public static class ToolCallAggregation {

		/**
		 * Maximum serialized bytes buffered while a streamed tool call or Responses round
		 * is assembled.
		 */
		private DataSize maxSize = DataSize.ofMegabytes(1);

		/**
		 * Maximum number of chunks or events buffered while a streamed tool call or
		 * Responses round is assembled.
		 */
		private int maxChunks = 8192;

		/**
		 * Maximum time a streamed tool call or Responses round may stay incomplete.
		 */
		private Duration maxDuration = Duration.ofMinutes(2);

		public DataSize getMaxSize() {
			return this.maxSize;
		}

		public void setMaxSize(DataSize maxSize) {
			this.maxSize = maxSize;
		}

		public int getMaxChunks() {
			return this.maxChunks;
		}

		public void setMaxChunks(int maxChunks) {
			this.maxChunks = maxChunks;
		}

		public Duration getMaxDuration() {
			return this.maxDuration;
		}

		public void setMaxDuration(Duration maxDuration) {
			this.maxDuration = maxDuration;
		}

	}

	public static class ResponsesStream {

		/**
		 * Maximum cumulative serialized event bytes admitted in one Responses stream.
		 * Unset inherits
		 * {@code spring.ai.openrouter.chat.tool-call-aggregation.max-size}.
		 */
		private @Nullable DataSize maxSize;

		/**
		 * Maximum number of events or output items admitted in one Responses stream.
		 * Unset inherits
		 * {@code spring.ai.openrouter.chat.tool-call-aggregation.max-chunks}.
		 */
		private @Nullable Integer maxChunks;

		/**
		 * Maximum time a Responses stream may stay open after its first stateful event.
		 * Unset inherits
		 * {@code spring.ai.openrouter.chat.tool-call-aggregation.max-duration}.
		 */
		private @Nullable Duration maxDuration;

		public @Nullable DataSize getMaxSize() {
			return this.maxSize;
		}

		public void setMaxSize(@Nullable DataSize maxSize) {
			this.maxSize = maxSize;
		}

		public @Nullable Integer getMaxChunks() {
			return this.maxChunks;
		}

		public void setMaxChunks(@Nullable Integer maxChunks) {
			this.maxChunks = maxChunks;
		}

		public @Nullable Duration getMaxDuration() {
			return this.maxDuration;
		}

		public void setMaxDuration(@Nullable Duration maxDuration) {
			this.maxDuration = maxDuration;
		}

	}

}
