package de.subhransu.openrouter.springai.chat;

import de.subhransu.openrouter.springai.support.OptionChecks;
import de.subhransu.openrouter.springai.support.RequestExtensions;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.support.OptionSnapshots;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.StructuredOutputChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.lang.Contract;
import org.springframework.util.Assert;
import org.springframework.util.LinkedCaseInsensitiveMap;

public class OpenRouterChatOptions implements ToolCallingChatOptions, StructuredOutputChatOptions {

	private static final Log logger = LogFactory.getLog(OpenRouterChatOptions.class);

	private static final Set<String> TOOL_CHOICE_MODES = Set.of("auto", "none", "required");

	private @Nullable String model;

	private @Nullable List<String> models;

	private @Nullable OpenRouterRequestMode requestMode;

	private @Nullable Double frequencyPenalty;

	private @Nullable Integer maxTokens;

	private @Nullable Integer maxCompletionTokens;

	private @Nullable Double presencePenalty;

	private @Nullable List<String> stopSequences;

	private @Nullable Double temperature;

	private @Nullable Integer topK;

	private @Nullable Double topP;

	private @Nullable Double repetitionPenalty;

	private @Nullable Double minP;

	private @Nullable Double topA;

	private @Nullable Integer seed;

	private @Nullable String user;

	private @Nullable String sessionId;

	private @Nullable OpenRouterTrace trace;

	private @Nullable Boolean logprobs;

	private @Nullable Integer topLogprobs;

	private @Nullable Map<String, Integer> logitBias;

	private @Nullable String verbosity;

	private @Nullable String promptCacheKey;

	private @Nullable OpenRouterPromptCacheOptions promptCacheOptions;

	private @Nullable String prediction;

	private @Nullable OpenRouterResponseFormat responseFormat;

	private @Nullable Boolean parallelToolCalls;

	private @Nullable Boolean toolStrict;

	private @Nullable Object toolChoice;

	private @Nullable List<OpenRouterServerTool> serverTools;

	private @Nullable OpenRouterProviderPreferences provider;

	private @Nullable OpenRouterReasoningOptions reasoning;

	private @Nullable OpenRouterServiceTier serviceTier;

	private @Nullable Map<String, @Nullable Object> metadata;

	private @Nullable String route;

	private @Nullable Boolean includeUsage;

	private @Nullable List<String> modalities;

	private @Nullable OpenRouterAudioOptions audio;

	private @Nullable Map<String, @Nullable Object> imageConfig;

	private @Nullable Map<String, @Nullable Object> extraBody;

	private @Nullable Map<String, @Nullable Object> providerExtraBody;

	private @Nullable Map<String, String> customHeaders;

	private @Nullable String outputSchema;

	private @Nullable List<ToolCallback> toolCallbacks = new ArrayList<>();

	private @Nullable Map<String, Object> toolContext;

	public static Builder builder() {
		return new Builder();
	}

	@Override
	public Builder mutate() {
		return new Builder(this);
	}

	@Contract("!null -> !null")
	public static @Nullable OpenRouterChatOptions fromOptions(@Nullable ChatOptions options) {
		if (options == null) {
			return null;
		}
		if (options instanceof OpenRouterChatOptions openRouterOptions) {
			return openRouterOptions.mutate().build();
		}
		Builder builder = OpenRouterChatOptions.builder()
			.requestMode(null)
			.model(options.getModel())
			.frequencyPenalty(options.getFrequencyPenalty())
			.maxTokens(options.getMaxTokens())
			.presencePenalty(options.getPresencePenalty())
			.stopSequences(options.getStopSequences())
			.temperature(options.getTemperature())
			.topK(options.getTopK())
			.topP(options.getTopP());
		if (options instanceof ToolCallingChatOptions toolCallingOptions) {
			builder.toolCallbacks(toolCallingOptions.getToolCallbacks())
				.toolContext(toolCallingOptions.getToolContext());
		}
		if (options instanceof StructuredOutputChatOptions structuredOutputOptions) {
			builder.outputSchema(structuredOutputOptions.getOutputSchema());
		}
		return builder.build();
	}

	public OpenRouterChatOptions merge(@Nullable OpenRouterChatOptions runtimeOptions) {
		if (runtimeOptions == null) {
			return this.mutate().build();
		}
		Builder builder = this.mutate();
		builder.model(value(runtimeOptions.model, this.model));
		builder.models(value(runtimeOptions.models, this.models));
		builder.requestMode(value(runtimeOptions.requestMode, this.requestMode));
		builder.frequencyPenalty(value(runtimeOptions.frequencyPenalty, this.frequencyPenalty));
		builder.maxTokens(value(runtimeOptions.maxTokens, this.maxTokens));
		builder.maxCompletionTokens(value(runtimeOptions.maxCompletionTokens, this.maxCompletionTokens));
		builder.presencePenalty(value(runtimeOptions.presencePenalty, this.presencePenalty));
		builder.stopSequences(value(runtimeOptions.stopSequences, this.stopSequences));
		builder.temperature(value(runtimeOptions.temperature, this.temperature));
		builder.topK(value(runtimeOptions.topK, this.topK));
		builder.topP(value(runtimeOptions.topP, this.topP));
		builder.repetitionPenalty(value(runtimeOptions.repetitionPenalty, this.repetitionPenalty));
		builder.minP(value(runtimeOptions.minP, this.minP));
		builder.topA(value(runtimeOptions.topA, this.topA));
		builder.seed(value(runtimeOptions.seed, this.seed));
		builder.user(value(runtimeOptions.user, this.user));
		builder.sessionId(value(runtimeOptions.sessionId, this.sessionId));
		builder.trace(value(runtimeOptions.trace, this.trace));
		builder.logprobs(value(runtimeOptions.logprobs, this.logprobs));
		builder.topLogprobs(value(runtimeOptions.topLogprobs, this.topLogprobs));
		builder.logitBias(value(runtimeOptions.logitBias, this.logitBias));
		builder.verbosity(value(runtimeOptions.verbosity, this.verbosity));
		builder.promptCacheKey(value(runtimeOptions.promptCacheKey, this.promptCacheKey));
		builder.promptCacheOptions(value(runtimeOptions.promptCacheOptions, this.promptCacheOptions));
		builder.prediction(value(runtimeOptions.prediction, this.prediction));
		// responseFormat and outputSchema both choose the output format. As in Spring
		// AI's OpenAI options, where both write one field, a request that sets either
		// replaces the default pair instead of combining with the other default.
		boolean runtimeFormat = runtimeOptions.responseFormat != null || runtimeOptions.outputSchema != null;
		builder.responseFormat(runtimeFormat ? runtimeOptions.responseFormat : this.responseFormat);
		builder.outputSchema(runtimeFormat ? runtimeOptions.outputSchema : this.outputSchema);
		builder.parallelToolCalls(value(runtimeOptions.parallelToolCalls, this.parallelToolCalls));
		builder.toolStrict(value(runtimeOptions.toolStrict, this.toolStrict));
		builder.toolChoice(value(runtimeOptions.toolChoice, this.toolChoice));
		builder.serverTools(value(runtimeOptions.serverTools, this.serverTools));
		builder.provider(value(runtimeOptions.provider, this.provider));
		builder.reasoning(value(runtimeOptions.reasoning, this.reasoning));
		builder.serviceTier(value(runtimeOptions.serviceTier, this.serviceTier));
		builder.metadata(mergeMaps(this.metadata, runtimeOptions.metadata));
		builder.route(value(runtimeOptions.route, this.route));
		builder.includeUsage(value(runtimeOptions.includeUsage, this.includeUsage));
		builder.modalities(value(runtimeOptions.modalities, this.modalities));
		builder.audio(value(runtimeOptions.audio, this.audio));
		builder.imageConfig(value(runtimeOptions.imageConfig, this.imageConfig));
		builder.extraBody(mergeMaps(this.extraBody, runtimeOptions.extraBody));
		builder.providerExtraBody(mergeMaps(this.providerExtraBody, runtimeOptions.providerExtraBody));
		builder.customHeaders(mergeHeaders(this.customHeaders, runtimeOptions.customHeaders));
		// Framework merge semantics (ToolCallingChatOptions): runtime tool callbacks
		// replace the defaults wholesale rather than accumulating, so the executing
		// advisor sees exactly the tools that were advertised for this request.
		builder
			.toolCallbacks(ToolCallingChatOptions.mergeToolCallbacks(runtimeOptions.toolCallbacks, this.toolCallbacks));
		builder.toolContext(ToolCallingChatOptions.mergeToolContext(runtimeOptions.toolContext, this.toolContext));
		return builder.build();
	}

	private static <T> @Nullable T value(@Nullable T runtime, @Nullable T defaults) {
		return runtime != null ? runtime : defaults;
	}

	@Override
	public @Nullable String getModel() {
		return this.model;
	}

	public @Nullable List<String> getModels() {
		return readOnlyList(this.models);
	}

	public @Nullable OpenRouterRequestMode getRequestMode() {
		return this.requestMode;
	}

	@Override
	public @Nullable Double getFrequencyPenalty() {
		return this.frequencyPenalty;
	}

	@Override
	public @Nullable Integer getMaxTokens() {
		return this.maxTokens;
	}

	public @Nullable Integer getMaxCompletionTokens() {
		return this.maxCompletionTokens;
	}

	@Override
	public @Nullable Double getPresencePenalty() {
		return this.presencePenalty;
	}

	@Override
	public @Nullable List<String> getStopSequences() {
		return readOnlyList(this.stopSequences);
	}

	@Override
	public @Nullable Double getTemperature() {
		return this.temperature;
	}

	@Override
	public @Nullable Integer getTopK() {
		return this.topK;
	}

	@Override
	public @Nullable Double getTopP() {
		return this.topP;
	}

	public @Nullable Double getRepetitionPenalty() {
		return this.repetitionPenalty;
	}

	public @Nullable Double getMinP() {
		return this.minP;
	}

	public @Nullable Double getTopA() {
		return this.topA;
	}

	public @Nullable Integer getSeed() {
		return this.seed;
	}

	public @Nullable String getUser() {
		return this.user;
	}

	public @Nullable String getSessionId() {
		return this.sessionId;
	}

	public @Nullable OpenRouterTrace getTrace() {
		return this.trace;
	}

	public @Nullable Boolean getLogprobs() {
		return this.logprobs;
	}

	public @Nullable Integer getTopLogprobs() {
		return this.topLogprobs;
	}

	public @Nullable Map<String, Integer> getLogitBias() {
		return readOnlyMap(this.logitBias);
	}

	public @Nullable String getVerbosity() {
		return this.verbosity;
	}

	public @Nullable String getPromptCacheKey() {
		return this.promptCacheKey;
	}

	public @Nullable OpenRouterPromptCacheOptions getPromptCacheOptions() {
		return this.promptCacheOptions;
	}

	public @Nullable String getPrediction() {
		return this.prediction;
	}

	public @Nullable OpenRouterResponseFormat getResponseFormat() {
		return this.responseFormat;
	}

	public @Nullable Boolean getParallelToolCalls() {
		return this.parallelToolCalls;
	}

	public @Nullable Boolean getToolStrict() {
		return this.toolStrict;
	}

	public @Nullable Object getToolChoice() {
		return this.toolChoice;
	}

	public @Nullable List<OpenRouterServerTool> getServerTools() {
		return readOnlyList(this.serverTools);
	}

	public @Nullable OpenRouterProviderPreferences getProvider() {
		return this.provider;
	}

	public @Nullable OpenRouterReasoningOptions getReasoning() {
		return this.reasoning;
	}

	public @Nullable OpenRouterServiceTier getServiceTier() {
		return this.serviceTier;
	}

	public @Nullable Map<String, @Nullable Object> getMetadata() {
		return readOnlyMap(this.metadata);
	}

	public @Nullable String getRoute() {
		return this.route;
	}

	public @Nullable Boolean getIncludeUsage() {
		return this.includeUsage;
	}

	public @Nullable OpenRouterAudioOptions getAudio() {
		return this.audio;
	}

	public @Nullable List<String> getModalities() {
		return readOnlyList(this.modalities);
	}

	public @Nullable Map<String, @Nullable Object> getImageConfig() {
		return readOnlyMap(this.imageConfig);
	}

	public @Nullable Map<String, @Nullable Object> getProviderExtraBody() {
		return readOnlyMap(this.providerExtraBody);
	}

	public @Nullable Map<String, @Nullable Object> getExtraBody() {
		return readOnlyMap(this.extraBody);
	}

	public @Nullable Map<String, String> getCustomHeaders() {
		return readOnlyMap(this.customHeaders);
	}

	@Override
	public @Nullable String getOutputSchema() {
		return this.outputSchema;
	}

	@Override
	public @Nullable List<ToolCallback> getToolCallbacks() {
		return readOnlyList(this.toolCallbacks);
	}

	@Override
	public @Nullable Map<String, Object> getToolContext() {
		return readOnlyMap(this.toolContext);
	}

	private static <T> @Nullable List<T> copyList(@Nullable List<T> values) {
		return values == null ? null : new ArrayList<>(values);
	}

	private static <T> @Nullable List<T> combineLists(@Nullable List<T> defaults, @Nullable List<T> additions) {
		if (defaults == null) {
			return copyList(additions);
		}
		List<T> combined = new ArrayList<>(defaults);
		if (additions != null) {
			combined.addAll(additions);
		}
		return combined;
	}

	private static <T> @Nullable List<T> readOnlyList(@Nullable List<T> values) {
		return values == null ? null : Collections.unmodifiableList(values);
	}

	@Contract("!null -> !null")
	private static @Nullable Map<String, @Nullable Object> copyMap(@Nullable Map<String, @Nullable Object> values) {
		return values == null ? null : new LinkedHashMap<>(OptionSnapshots.map(values));
	}

	private static <V extends @Nullable Object> @Nullable Map<String, V> readOnlyMap(@Nullable Map<String, V> values) {
		return values == null ? null : Collections.unmodifiableMap(values);
	}

	private static @Nullable Map<String, @Nullable Object> mergeMaps(@Nullable Map<String, @Nullable Object> defaults,
			@Nullable Map<String, @Nullable Object> runtime) {
		if (defaults == null) {
			return copyMap(runtime);
		}
		Map<String, @Nullable Object> merged = copyMap(defaults);
		if (runtime != null) {
			merged.putAll(runtime);
		}
		return merged;
	}

	// Header names are case-insensitive, so a request value replaces a default value
	// whatever the spelling of the name.
	@Contract("!null -> !null")
	private static @Nullable Map<String, String> copyHeaders(@Nullable Map<String, String> headers) {
		if (headers == null) {
			return null;
		}
		Map<String, String> copy = new LinkedCaseInsensitiveMap<>(headers.size(), Locale.ROOT);
		copy.putAll(headers);
		return copy;
	}

	private static @Nullable Map<String, String> mergeHeaders(@Nullable Map<String, String> defaults,
			@Nullable Map<String, String> runtime) {
		if (defaults == null || runtime == null) {
			return runtime != null ? runtime : defaults;
		}
		Map<String, String> merged = new LinkedCaseInsensitiveMap<>(defaults.size() + runtime.size(), Locale.ROOT);
		merged.putAll(defaults);
		merged.putAll(runtime);
		return merged;
	}

	private static @Nullable Map<String, Object> copyToolContext(@Nullable Map<String, Object> values) {
		if (values == null) {
			return null;
		}
		Map<String, Object> copy = new LinkedHashMap<>();
		values.forEach((key, value) -> copy.put(key, OptionSnapshots.value(value)));
		return copy;
	}

	public static final class Builder
			implements ToolCallingChatOptions.Builder<Builder>, StructuredOutputChatOptions.Builder<Builder> {

		private OpenRouterChatOptions options;

		private Builder() {
			this.options = new OpenRouterChatOptions();
		}

		private Builder(OpenRouterChatOptions source) {
			this.options = new OpenRouterChatOptions();
			this.options.model = source.model;
			this.options.models = copyList(source.models);
			this.options.requestMode = source.requestMode;
			this.options.frequencyPenalty = source.frequencyPenalty;
			this.options.maxTokens = source.maxTokens;
			this.options.maxCompletionTokens = source.maxCompletionTokens;
			this.options.presencePenalty = source.presencePenalty;
			this.options.stopSequences = copyList(source.stopSequences);
			this.options.temperature = source.temperature;
			this.options.topK = source.topK;
			this.options.topP = source.topP;
			this.options.repetitionPenalty = source.repetitionPenalty;
			this.options.minP = source.minP;
			this.options.topA = source.topA;
			this.options.seed = source.seed;
			this.options.user = source.user;
			this.options.sessionId = source.sessionId;
			this.options.trace = source.trace;
			this.options.logprobs = source.logprobs;
			this.options.topLogprobs = source.topLogprobs;
			this.options.logitBias = source.logitBias == null ? null : new LinkedHashMap<>(source.logitBias);
			this.options.verbosity = source.verbosity;
			this.options.promptCacheKey = source.promptCacheKey;
			this.options.promptCacheOptions = source.promptCacheOptions;
			this.options.prediction = source.prediction;
			this.options.responseFormat = source.responseFormat;
			this.options.parallelToolCalls = source.parallelToolCalls;
			this.options.toolStrict = source.toolStrict;
			this.options.toolChoice = source.toolChoice;
			this.options.serverTools = copyList(source.serverTools);
			this.options.provider = source.provider;
			this.options.reasoning = source.reasoning;
			this.options.serviceTier = source.serviceTier;
			this.options.metadata = source.metadata == null ? null : new LinkedHashMap<>(source.metadata);
			this.options.route = source.route;
			this.options.includeUsage = source.includeUsage;
			this.options.modalities = copyList(source.modalities);
			this.options.audio = source.audio;
			this.options.imageConfig = source.imageConfig == null ? null : new LinkedHashMap<>(source.imageConfig);
			this.options.extraBody = source.extraBody == null ? null : new LinkedHashMap<>(source.extraBody);
			this.options.providerExtraBody = source.providerExtraBody == null ? null
					: new LinkedHashMap<>(source.providerExtraBody);
			this.options.customHeaders = copyHeaders(source.customHeaders);
			this.options.outputSchema = source.outputSchema;
			this.options.toolCallbacks = copyList(source.toolCallbacks);
			this.options.toolContext = source.toolContext == null ? null : new LinkedHashMap<>(source.toolContext);
		}

		@Override
		@SuppressWarnings({ "java:S1182", "java:S2975" }) // Spring AI's builder contract
															// requires clone().
		public Builder clone() {
			return new Builder(this.options);
		}

		@Override
		public Builder combineWith(ChatOptions.@Nullable Builder<?> builder) {
			if (builder == null) {
				return this;
			}
			OpenRouterChatOptions builderOptions = OpenRouterChatOptions.fromOptions(builder.build());
			if (builderOptions != null) {
				OpenRouterChatOptions combined = this.options.merge(builderOptions);
				// Builder composition appends lists; model/runtime merge replaces them.
				combined.toolCallbacks = combineLists(this.options.toolCallbacks, builderOptions.toolCallbacks);
				combined.stopSequences = combineLists(this.options.stopSequences, builderOptions.stopSequences);
				this.options = combined;
			}
			return this;
		}

		@Override
		public Builder model(@Nullable String model) {
			this.options.model = model;
			return this;
		}

		public Builder models(@Nullable List<String> models) {
			this.options.models = copyList(OptionChecks.noNullElements("models", models));
			return this;
		}

		public Builder requestMode(@Nullable OpenRouterRequestMode requestMode) {
			this.options.requestMode = requestMode;
			return this;
		}

		@Override
		public Builder frequencyPenalty(@Nullable Double frequencyPenalty) {
			this.options.frequencyPenalty = frequencyPenalty;
			return this;
		}

		@Override
		public Builder maxTokens(@Nullable Integer maxTokens) {
			this.options.maxTokens = maxTokens;
			return this;
		}

		public Builder maxCompletionTokens(@Nullable Integer maxCompletionTokens) {
			this.options.maxCompletionTokens = maxCompletionTokens;
			return this;
		}

		@Override
		public Builder presencePenalty(@Nullable Double presencePenalty) {
			this.options.presencePenalty = presencePenalty;
			return this;
		}

		@Override
		public Builder stopSequences(@Nullable List<String> stopSequences) {
			this.options.stopSequences = copyList(OptionChecks.noNullElements("stopSequences", stopSequences));
			return this;
		}

		@Override
		public Builder temperature(@Nullable Double temperature) {
			this.options.temperature = temperature;
			return this;
		}

		@Override
		public Builder topK(@Nullable Integer topK) {
			this.options.topK = topK;
			return this;
		}

		@Override
		public Builder topP(@Nullable Double topP) {
			this.options.topP = topP;
			return this;
		}

		public Builder repetitionPenalty(@Nullable Double repetitionPenalty) {
			this.options.repetitionPenalty = repetitionPenalty;
			return this;
		}

		public Builder minP(@Nullable Double minP) {
			this.options.minP = minP;
			return this;
		}

		public Builder topA(@Nullable Double topA) {
			this.options.topA = topA;
			return this;
		}

		public Builder seed(@Nullable Integer seed) {
			this.options.seed = seed;
			return this;
		}

		public Builder user(@Nullable String user) {
			this.options.user = user;
			return this;
		}

		/**
		 * Groups related requests, such as one conversation or agent run, sent as
		 * {@code session_id}. OpenRouter routes the requests of a session to the same
		 * provider. At most 256 characters.
		 */
		public Builder sessionId(@Nullable String sessionId) {
			this.options.sessionId = OptionChecks.sessionId(sessionId);
			return this;
		}

		/**
		 * Observability metadata, sent as {@code trace}. A per-request trace replaces the
		 * default trace as a whole.
		 */
		public Builder trace(@Nullable OpenRouterTrace trace) {
			this.options.trace = trace;
			return this;
		}

		/**
		 * Whether to return the log probability of each output token, sent as
		 * {@code logprobs}. Chat Completions only. Read the result with
		 * {@link OpenRouterLogprobs#from}.
		 */
		public Builder logprobs(@Nullable Boolean logprobs) {
			this.options.logprobs = logprobs;
			return this;
		}

		/**
		 * Number of most likely alternatives, from 0 to 20, to return for each output
		 * token, sent as {@code top_logprobs}. Chat Completions also requires
		 * {@code logprobs=true}.
		 */
		public Builder topLogprobs(@Nullable Integer topLogprobs) {
			OptionChecks.topLogprobs("topLogprobs", topLogprobs);
			this.options.topLogprobs = topLogprobs;
			return this;
		}

		/**
		 * Bias from -100 to 100 added to the logits of tokens, keyed by token ID in the
		 * model's tokenizer, sent as {@code logit_bias}. Chat Completions only. A request
		 * map replaces the default map.
		 */
		public Builder logitBias(@Nullable Map<String, Integer> logitBias) {
			if (logitBias != null) {
				logitBias.forEach((token, bias) -> {
					if (token == null || bias == null) {
						throw new IllegalArgumentException(
								"logitBias must not contain null token IDs or biases, but was "
										+ OptionChecks.describe(logitBias));
					}
				});
			}
			this.options.logitBias = logitBias == null ? null : new LinkedHashMap<>(logitBias);
			return this;
		}

		/**
		 * Response length and detail: low, medium, high, xhigh or max, sent as
		 * {@code verbosity} in Chat Completions and {@code text.verbosity} in Responses.
		 */
		public Builder verbosity(@Nullable String verbosity) {
			OptionChecks.verbosity("verbosity", verbosity);
			this.options.verbosity = verbosity;
			return this;
		}

		/**
		 * Key that groups requests sharing a prompt prefix for provider caching, sent as
		 * {@code prompt_cache_key}. Without a session ID, OpenRouter also uses it for
		 * sticky routing.
		 */
		public Builder promptCacheKey(@Nullable String promptCacheKey) {
			if (promptCacheKey != null && promptCacheKey.isEmpty()) {
				throw new IllegalArgumentException("promptCacheKey must not be empty; leave it unset instead");
			}
			this.options.promptCacheKey = promptCacheKey;
			return this;
		}

		/**
		 * Request-level prompt-cache controls, sent as {@code prompt_cache_options}.
		 * OpenRouter applies them to OpenAI models that support explicit prompt caching.
		 */
		public Builder promptCacheOptions(@Nullable OpenRouterPromptCacheOptions promptCacheOptions) {
			this.options.promptCacheOptions = promptCacheOptions;
			return this;
		}

		/**
		 * Text that the response is expected to largely repeat, such as a file being
		 * edited, sent as a {@code content} prediction. Supporting models answer faster.
		 * Chat Completions only.
		 */
		public Builder prediction(@Nullable String prediction) {
			this.options.prediction = prediction;
			return this;
		}

		public Builder responseFormat(@Nullable OpenRouterResponseFormat responseFormat) {
			this.options.responseFormat = responseFormat;
			return this;
		}

		/**
		 * Strictness for every function tool: null omits the flag, false disables it,
		 * true validates the supplied schema without rewriting it. Provider support is
		 * required. Independent of response-format strictness.
		 */
		public Builder toolStrict(@Nullable Boolean toolStrict) {
			this.options.toolStrict = toolStrict;
			return this;
		}

		public Builder parallelToolCalls(@Nullable Boolean parallelToolCalls) {
			this.options.parallelToolCalls = parallelToolCalls;
			return this;
		}

		/**
		 * Tools that OpenRouter runs itself, sent in {@code tools} next to the function
		 * tools. A request list replaces the default list.
		 */
		public Builder serverTools(@Nullable List<OpenRouterServerTool> serverTools) {
			this.options.serverTools = copyList(OptionChecks.noNullElements("serverTools", serverTools));
			return this;
		}

		public Builder serverTools(OpenRouterServerTool... serverTools) {
			return serverTools(List.of(serverTools));
		}

		/**
		 * Accepts auto, none, required, or a named function in either endpoint's shape.
		 * Chat Completions also accepts one of the {@link #serverTools server tools} as
		 * {@code {type:openrouter:web_search}}. Legacy objects containing only a type of
		 * auto, none, or required are also accepted. A string other than auto, none or
		 * required is rejected here; the mapper converts named choices to the selected
		 * mode and rejects other shapes.
		 */
		public Builder toolChoice(@Nullable Object toolChoice) {
			if (toolChoice instanceof String mode && !TOOL_CHOICE_MODES.contains(mode)) {
				throw new IllegalArgumentException("toolChoice " + OptionChecks.describe(mode)
						+ " is not supported; use auto, none, required or a named function "
						+ "({type:function,name:...} or {type:function,function:{name:...}})");
			}
			this.options.toolChoice = OptionSnapshots.value(toolChoice);
			return this;
		}

		public Builder provider(@Nullable OpenRouterProviderPreferences provider) {
			this.options.provider = provider;
			return this;
		}

		public Builder reasoning(@Nullable OpenRouterReasoningOptions reasoning) {
			this.options.reasoning = reasoning;
			return this;
		}

		public Builder serviceTier(@Nullable OpenRouterServiceTier serviceTier) {
			this.options.serviceTier = serviceTier;
			return this;
		}

		public Builder metadata(@Nullable Map<String, @Nullable Object> metadata) {
			this.options.metadata = copyMap(metadata);
			return this;
		}

		public Builder route(@Nullable String route) {
			this.options.route = route;
			return this;
		}

		public Builder includeUsage(@Nullable Boolean includeUsage) {
			this.options.includeUsage = includeUsage;
			return this;
		}

		/**
		 * Voice and encoding for audio output; requires streaming and the audio modality.
		 */
		public Builder audio(@Nullable OpenRouterAudioOptions audio) {
			this.options.audio = audio;
			return this;
		}

		/**
		 * Output modalities to request, e.g. {@code ["image", "text"]} for
		 * image-generating chat models. Values are lower-cased, because OpenRouter
		 * documents lower-case modalities; an undocumented value is sent and logged once
		 * as a warning.
		 */
		public Builder modalities(@Nullable List<String> modalities) {
			OptionChecks.noNullElements("modalities", modalities);
			this.options.modalities = modalities == null ? null
					: new ArrayList<>(modalities.stream().map(modality -> modality.toLowerCase(Locale.ROOT)).toList());
			if (this.options.modalities != null) {
				for (String modality : this.options.modalities) {
					OptionChecks.warnIfUnknown(logger, "modality", modality, OpenRouterModality.VALUES);
				}
			}
			return this;
		}

		public Builder modalities(OpenRouterModality @Nullable ... modalities) {
			// A null element stays null, so the list setter rejects it with its position.
			return modalities(modalities == null ? null
					: Arrays.stream(modalities).map(modality -> modality != null ? modality.value() : null).toList());
		}

		/**
		 * Model-specific image generation configuration forwarded as
		 * {@code image_config}, e.g. {@code {"aspect_ratio": "16:9"}}.
		 */
		public Builder imageConfig(@Nullable Map<String, @Nullable Object> imageConfig) {
			this.options.imageConfig = copyMap(imageConfig);
			return this;
		}

		/**
		 * Provider routing fields without a typed option, such as {@code only},
		 * {@code zdr} or {@code options}, added inside the {@code provider} object. A
		 * field that {@link OpenRouterProviderPreferences} sets is rejected.
		 */
		public Builder providerExtraBody(@Nullable Map<String, @Nullable Object> providerExtraBody) {
			this.options.providerExtraBody = RequestExtensions.provider(providerExtraBody, null);
			return this;
		}

		/**
		 * OpenRouter request fields without a typed option, such as {@code plugins}, sent
		 * at the root of the request in both request modes. A request map is merged into
		 * the default map by key. A field that the library or a typed option writes, such
		 * as {@code model} or {@code tools}, is rejected.
		 */
		public Builder extraBody(@Nullable Map<String, @Nullable Object> extraBody) {
			this.options.extraBody = RequestExtensions.chat(extraBody, false);
			return this;
		}

		/**
		 * HTTP headers sent with the request, in both request modes, in calls and
		 * streams. A request map is merged into the default map by header name, ignoring
		 * case, and a request value replaces a default value. Headers that the OpenRouter
		 * client sets itself are rejected: Authorization, Content-Type, Accept,
		 * HTTP-Referer, X-OpenRouter-Title, its alias X-Title, and
		 * X-OpenRouter-Categories. Names must be HTTP tokens and values visible ASCII
		 * with spaces or tabs only between characters. The values are redacted from HTTP
		 * error details.
		 */
		public Builder customHeaders(@Nullable Map<String, String> customHeaders) {
			this.options.customHeaders = copyHeaders(OptionChecks.customHeaders(customHeaders));
			return this;
		}

		@Override
		public Builder outputSchema(@Nullable String outputSchema) {
			this.options.outputSchema = outputSchema;
			return this;
		}

		@Override
		public Builder toolCallbacks(@Nullable List<ToolCallback> toolCallbacks) {
			this.options.toolCallbacks = copyList(toolCallbacks);
			return this;
		}

		@Override
		public Builder toolCallbacks(ToolCallback... toolCallbacks) {
			Assert.notNull(toolCallbacks, "toolCallbacks cannot be null");
			this.options.toolCallbacks = combineLists(this.options.toolCallbacks, List.of(toolCallbacks));
			return this;
		}

		@Override
		public Builder toolContext(@Nullable Map<String, Object> toolContext) {
			this.options.toolContext = toolContext == null ? null
					: copyToolContext(ToolCallingChatOptions.mergeToolContext(toolContext, this.options.toolContext));
			return this;
		}

		@Override
		public Builder toolContext(String key, Object value) {
			if (this.options.toolContext == null) {
				this.options.toolContext = new LinkedHashMap<>();
			}
			this.options.toolContext.put(key, OptionSnapshots.value(value));
			return this;
		}

		@Override
		public OpenRouterChatOptions build() {
			// merge() builds through here, so this also rejects a default extraBody key
			// that meets a typed request option. The DTOs check low-level requests.
			OptionChecks.rejectTypedConflicts(this.options.extraBody,
					RequestExtensions.typed("logprobs", this.options.logprobs, "top_logprobs", this.options.topLogprobs,
							"logit_bias", this.options.logitBias, "verbosity", this.options.verbosity,
							"prompt_cache_key", this.options.promptCacheKey));
			// Detached snapshot: mutating this builder after build() must not leak into
			// the returned options. The copy constructor also deep-copies collections.
			return new Builder(this.options).options;
		}

	}

}
