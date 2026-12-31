package de.subhransu.openrouter.springai.api.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pins the exact JSON wire key paths serialized by every OpenRouter request DTO so a
 * misspelled {@code @JsonProperty} cannot hide behind round-trip tests.
 */
@Tag("api")
@Tag("api.wire")
class WireContractKeyTests {

	private static final List<String> PROVIDER_KEYS = List.of("provider.allow_fallbacks", "provider.data_collection",
			"provider.ignore[]", "provider.only[]", "provider.order[]", "provider.quantizations[]",
			"provider.require_parameters", "provider.sort", "provider.zdr");

	private final ObjectMapper json = new ObjectMapper();

	@Test
	void chatCompletionRequestWireKeysMatchOpenRouterContract() {
		ChatCompletionRequest request = ChatCompletionRequest.builder()
			.model("openai/gpt-5.4")
			.models(List.of("anthropic/claude-sonnet-4"))
			.messages(List.of(new ChatMessage("assistant", "hi", "assistant", "call-1",
					List.of(new ToolCall("call-1", "function", new FunctionCall("lookup", "{}"))))))
			.temperature(0.5)
			.topP(0.9)
			.topK(40)
			.frequencyPenalty(0.1)
			.presencePenalty(0.2)
			.repetitionPenalty(1.05)
			.minP(0.05)
			.topA(0.2)
			.maxTokens(256)
			.maxCompletionTokens(512)
			.stop(List.of("END"))
			.seed(7)
			.user("user-1")
			.stream(true)
			.responseFormat(Map.of("type", "json_object"))
			.tools(List.of(new Tool("function",
					new FunctionDefinition("lookup", "desc", this.json.valueToTree(Map.of("type", "object")), true))))
			.toolChoice("auto")
			.parallelToolCalls(true)
			.provider(providerPreferences())
			.reasoning(new ReasoningOptions("medium", 1024, false, true, "auto", "pro", "all_turns"))
			.serviceTier("auto")
			.metadata(Map.of("k", "v"))
			.route("fallback")
			.usage(new UsageConfig(true))
			.modalities(List.of("text", "audio"))
			.imageConfig(Map.of("aspect_ratio", "1:1"))
			.audio(new AudioConfig("alloy", "pcm16"))
			.sessionId("sess-1")
			.trace(Map.of("trace_id", "t-1"))
			.logprobs(true)
			.topLogprobs(2)
			.logitBias(Map.of("42", 1))
			.verbosity("medium")
			.promptCacheKey("cache-1")
			.promptCacheOptions(new PromptCacheOptions("explicit", "30m"))
			.prediction(Prediction.content("expected"))
			.extraBody(Map.of("plugins", List.of(Map.of("id", "web"))))
			.build();

		assertThat(keyPaths(this.json.valueToTree(request))).containsExactlyElementsOf(withProvider("audio.format",
				"audio.voice", "frequency_penalty", "image_config.aspect_ratio", "logit_bias.42", "logprobs",
				"max_completion_tokens", "max_tokens", "messages[].content", "messages[].name", "messages[].role",
				"messages[].tool_call_id", "messages[].tool_calls[].function.arguments",
				"messages[].tool_calls[].function.name", "messages[].tool_calls[].id", "messages[].tool_calls[].type",
				"metadata.k", "min_p", "modalities[]", "model", "models[]", "parallel_tool_calls", "plugins[].id",
				"prediction.content", "prediction.type", "presence_penalty", "prompt_cache_key",
				"prompt_cache_options.mode", "prompt_cache_options.ttl", "reasoning.context", "reasoning.effort",
				"reasoning.enabled", "reasoning.exclude", "reasoning.max_tokens", "reasoning.mode", "reasoning.summary",
				"repetition_penalty", "response_format.type", "route", "seed", "service_tier", "session_id", "stop[]",
				"stream", "temperature", "tool_choice", "tools[].function.description", "tools[].function.name",
				"tools[].function.parameters.type", "tools[].function.strict", "tools[].type", "top_a", "top_k",
				"top_logprobs", "top_p", "trace.trace_id", "usage.include", "user", "verbosity"));
	}

	@Test
	void responsesRequestWireKeysMatchOpenRouterContract() {
		ResponsesRequest request = ResponsesRequest.builder()
			.model("openai/gpt-5.4")
			.models(List.of("anthropic/claude-sonnet-4"))
			.input("hello")
			.instructions("be concise")
			.maxOutputTokens(256)
			.stream(true)
			.temperature(0.3)
			.topP(0.95)
			.topK(20)
			.frequencyPenalty(0.1)
			.presencePenalty(0.2)
			.stop(List.of("END"))
			.metadata(Map.of("k", "v"))
			.provider(providerPreferences())
			.reasoning(new ReasoningOptions("low", 512, true, true, "auto", "pro", "all_turns"))
			.route("fallback")
			.serviceTier("auto")
			.user("user-1")
			.parallelToolCalls(false)
			.toolChoice("auto")
			.tools(List.of(new ResponsesTool("function", "lookup", "desc",
					this.json.valueToTree(Map.of("type", "object")), true)))
			.modalities(List.of("text"))
			.imageConfig(Map.of("aspect_ratio", "16:9"))
			.text(Map.of("verbosity", "low"))
			.sessionId("sess-1")
			.trace(Map.of("trace_id", "t-1"))
			.topLogprobs(3)
			.promptCacheKey("cache-1")
			.promptCacheOptions(new PromptCacheOptions("explicit", "5m"))
			.build();

		assertThat(keyPaths(this.json.valueToTree(request))).containsExactlyElementsOf(withProvider("frequency_penalty",
				"image_config.aspect_ratio", "input", "instructions", "max_output_tokens", "metadata.k", "modalities[]",
				"model", "models[]", "parallel_tool_calls", "presence_penalty", "prompt_cache_key",
				"prompt_cache_options.mode", "prompt_cache_options.ttl", "reasoning.context", "reasoning.effort",
				"reasoning.enabled", "reasoning.exclude", "reasoning.max_tokens", "reasoning.mode", "reasoning.summary",
				"route", "service_tier", "session_id", "stop[]", "stream", "temperature", "text.verbosity",
				"tool_choice", "tools[].description", "tools[].name", "tools[].parameters.type", "tools[].strict",
				"tools[].type", "top_k", "top_logprobs", "top_p", "trace.trace_id", "user"));
	}

	@Test
	void embeddingsImagesDecisionsAndAudioRequestWireKeysMatchOpenRouterContract() {
		EmbeddingsRequest embeddings = new EmbeddingsRequest("openai/text-embedding-3-small", List.of("hi"), "float",
				1536, "user-1", providerPreferences(), "sess-1", Map.of("trace_id", "t-1"), "query");
		assertThat(keyPaths(this.json.valueToTree(embeddings))).containsExactlyElementsOf(withProvider("dimensions",
				"encoding_format", "input[]", "input_type", "model", "session_id", "trace.trace_id", "user"));

		ImagesRequest images = new ImagesRequest("openai/gpt-image-1", "a cat", 1, "1024x1024", "high", "1:1", "high",
				"png", "transparent", 80, 42, true, List.of(ContentPart.text("ref")),
				Map.of("order", List.of("openai")), "sess-1", Map.of("trace_id", "t-1"), "url", "user-1",
				ContentPart.text("markup"), List.of(Map.of("data", "state")), 8, 120);
		assertThat(keyPaths(this.json.valueToTree(images))).containsExactly("aspect_ratio", "background", "frame_count",
				"frame_duration_ms", "image_edit_details[].data", "input_references[].text", "input_references[].type",
				"markup.text", "markup.type", "model", "n", "output_compression", "output_format", "prompt",
				"provider.order[]", "quality", "resolution", "response_format", "seed", "session_id", "size", "stream",
				"trace.trace_id", "user");

		DecisionsRequest decisions = new DecisionsRequest("openrouter/decision", "state",
				Map.of("ok", new DecisionsRequest.Question("noul", "check", Map.of("true", "yes"))),
				providerPreferences(), "user-1", "sess-1", Map.of("trace_id", "t-1"),
				Map.of("photo", new DecisionsRequest.ImageAsset("png", "AQID")), "2026-10-28");
		assertThat(keyPaths(this.json.valueToTree(decisions)))
			.containsExactlyElementsOf(withProvider("assets.photo.data_base64", "assets.photo.format", "model",
					"questions.ok.criteria.true", "questions.ok.instructions", "questions.ok.type", "reference_date",
					"session_id", "state", "trace.trace_id", "user"));

		SpeechRequest speech = new SpeechRequest("openai/tts-1", "hello", "alloy", "mp3", 1.0, "calm",
				providerPreferences(), "user-1", "sess-1", Map.of("trace_id", "t-1"), List.of(ContentPart.text("ref")),
				"url", true, "sse", List.of("word"));
		assertThat(keyPaths(this.json.valueToTree(speech)))
			.containsExactlyElementsOf(withProvider("input", "input_references[].text", "input_references[].type",
					"instructions", "model", "output_delivery", "response_format", "separate_tracks", "session_id",
					"speed", "stream_format", "timestamp_granularities[]", "trace.trace_id", "user", "voice"));

		TranscriptionRequest transcription = new TranscriptionRequest("openai/whisper-1",
				TranscriptionRequest.InputAudio.inline("AQID", "wav"), "en", 0.0, "verbose_json", List.of("word"), true,
				List.of("OpenRouter"), providerPreferences(), "user-1", "sess-1", Map.of("trace_id", "t-1"), "context");
		assertThat(keyPaths(this.json.valueToTree(transcription))).containsExactlyElementsOf(withProvider("diarize",
				"input_audio.data", "input_audio.format", "keyterms[]", "language", "model", "prompt",
				"response_format", "session_id", "temperature", "timestamp_granularities[]", "trace.trace_id", "user"));
	}

	@Test
	void aDecisionAnswerKeepsTheFieldsOfOtherQuestionTypes() {
		DecisionsResponse response = this.json.readValue(
				"""
						{"truncated":true,"answers":{"due":{"type":"extract_date","value":"2026-10-02","confidence":0.9,"p_null":0.01}}}
						""",
				DecisionsResponse.class);

		assertThat(response.extensions()).isEqualTo(Map.of("truncated", true));
		DecisionsResponse.Answer due = response.answers().get("due");
		assertThat(due.confidence()).isEqualTo(0.9);
		assertThat(due.extensions()).isEqualTo(Map.of("value", "2026-10-02", "p_null", 0.01));
	}

	private static List<String> withProvider(String... keys) {
		return Stream.concat(PROVIDER_KEYS.stream(), Stream.of(keys)).sorted().toList();
	}

	private static ProviderPreferences providerPreferences() {
		return new ProviderPreferences(true, true, "allow", List.of("openai"), List.of("other"), List.of("fp16"),
				"price", Map.of("only", List.of("openai"), "zdr", true));
	}

	private static List<String> keyPaths(JsonNode root) {
		return collectKeyPaths(root, "").sorted().toList();
	}

	private static Stream<String> collectKeyPaths(JsonNode node, String prefix) {
		if (node.isArray()) {
			return node.isEmpty() ? Stream.of(prefix + "[]") : collectKeyPaths(node.get(0), prefix + "[]");
		}
		if (!node.isObject()) {
			return Stream.of(prefix);
		}
		return node.properties()
			.stream()
			.flatMap(entry -> collectKeyPaths(entry.getValue(),
					prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey()));
	}

}
