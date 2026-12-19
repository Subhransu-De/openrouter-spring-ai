package de.subhransu.openrouter.springai.chat.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionResponse;
import de.subhransu.openrouter.springai.api.dto.ChatMessage;
import de.subhransu.openrouter.springai.api.dto.Choice;
import de.subhransu.openrouter.springai.api.dto.ChoiceError;
import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.Delta;
import de.subhransu.openrouter.springai.api.dto.FunctionCall;
import de.subhransu.openrouter.springai.api.dto.ResponseError;
import de.subhransu.openrouter.springai.api.dto.ToolCall;
import de.subhransu.openrouter.springai.api.dto.Usage;
import de.subhransu.openrouter.springai.chat.errors.OpenRouterTransientChoiceException;
import de.subhransu.openrouter.springai.errors.OpenRouterTruncatedResponseException;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import tools.jackson.databind.ObjectMapper;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.content.Media;
import org.springframework.util.MimeTypeUtils;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;
import reactor.test.publisher.TestPublisher;

class OpenRouterStreamingToolCallAggregatorTests {

	private static final String DELIVERED_EXTENSIONS = "deliveredExtensionSequences";

	private static final String CHUNK_OBJECT = "chat.completion.chunk";

	private static final String MODEL = "openai/gpt-5.4-mini";

	private final OpenRouterStreamingToolCallAggregator aggregator = ResponseMappers.aggregator();

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void terminalTextPreservesNullEmptyAndUnicodeFieldsIndependently() {
		for (String first : java.util.Arrays.asList(null, "", "first-😀")) {
			for (String second : java.util.Arrays.asList(null, "", "second-漢")) {
				for (String third : java.util.Arrays.asList(null, "", "third-ह")) {
					Choice tool = toolFragment(0, 0, "call-0", "lookup", "{}");
					Flux<ChatCompletionChunk> source = Flux.just(
							chunk(new Choice(0, null,
									new Delta("assistant", first, second, tool.delta().toolCalls(), null, null, third),
									null, null)),
							chunk(new Choice(0, null, new Delta(null, second, third, null, null, null, first), null,
									null)),
							chunk(new Choice(0, null, new Delta(null, third, first, null, null, null, second), null,
									null)),
							chunk(finishChoice(0)));
					StepVerifier.create(ResponseMappers.aggregate(this.aggregator, source)).assertNext(merged -> {
						Delta delta = merged.choices().get(0).delta();
						assertThat(delta.content()).isEqualTo(expectedText(first, second, third));
						assertThat(delta.reasoning()).isEqualTo(expectedText(second, third, first));
						assertThat(delta.refusal()).isEqualTo(expectedText(third, first, second));
					}).verifyComplete();
				}
			}
		}
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void toolCallDeltasStreamAheadOfTheMergedChunkOnlyWhenRequested() {
		ChatCompletionChunk first = chunk(toolFragment(0, 0, "call-0", "lookup", "{\"city\":"));
		ChatCompletionChunk text = chunk(textChoice(0, "between"));
		ChatCompletionChunk second = chunk(toolFragment(0, 0, null, null, "\"Oslo\"}"));
		ChatCompletionChunk last = chunk(finishChoice(0));

		List<OpenRouterStreamingToolCallAggregator.Output> outputs = this.aggregator
			.aggregate(Flux.just(first, text, second, last))
			.collectList()
			.block();
		assertThat(outputs).extracting(OpenRouterStreamingToolCallAggregator.Output::toolCallDelta)
			.containsExactly(true, true, false);
		assertThat(outputs.get(0).chunk()).isEqualTo(first);
		assertThat(outputs.get(1).chunk()).isEqualTo(second);
		assertThat(outputs.get(2).chunk().choices().get(0).delta().toolCalls().get(0).function().arguments())
			.isEqualTo("{\"city\":\"Oslo\"}");
		// A call that completes in the chunk it starts in has no delta.
		Choice whole = toolFragment(0, 0, "call-0", "lookup", "{}");
		ChatCompletionChunk complete = chunk(new Choice(0, null, whole.delta(), "tool_calls", null, null, Map.of()));
		assertThat(this.aggregator.aggregate(Flux.just(complete)).collectList().block())
			.extracting(OpenRouterStreamingToolCallAggregator.Output::toolCallDelta)
			.containsExactly(false);
		// The finish chunk of a call that already streamed carries its last fragment.
		Choice tail = toolFragment(0, 0, null, null, "\"Oslo\"}");
		ChatCompletionChunk finish = chunk(new Choice(0, null, tail.delta(), "tool_calls", null, null, Map.of()));
		List<OpenRouterStreamingToolCallAggregator.Output> finished = this.aggregator
			.aggregate(Flux.just(first, finish))
			.collectList()
			.block();
		assertThat(finished).extracting(OpenRouterStreamingToolCallAggregator.Output::toolCallDelta)
			.containsExactly(true, true, false);
		assertThat(finished.get(1).chunk()).isEqualTo(finish);
		// A failed choice has no delta: the merged chunk reports the failure.
		ChatCompletionChunk failure = chunk(new Choice(0, null, tail.delta(), null, null,
				new ChoiceError("503", "Provider failed during tool call", Map.of())));
		assertThat(this.aggregator.aggregate(Flux.just(first, failure)).collectList().block())
			.extracting(OpenRouterStreamingToolCallAggregator.Output::toolCallDelta)
			.containsExactly(true, false);
	}

	private static Map<String, Object> nullValue(String key) {
		Map<String, Object> value = new java.util.HashMap<>();
		value.put(key, null);
		return value;
	}

	private static String expectedText(String... values) {
		return java.util.Arrays.stream(values).allMatch(java.util.Objects::isNull) ? null
				: java.util.Arrays.stream(values)
					.filter(java.util.Objects::nonNull)
					.collect(java.util.stream.Collectors.joining());
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void terminalLogprobsMatchIncrementalMergingAcrossOpaqueAndNullValues() {
		List<Map<String, Object>> extensions = List.of(Map.of(), nullValue("logprobs"), Map.of("logprobs", "opaque"),
				Map.of("logprobs", Map.of()),
				Map.of("logprobs", Map.of("content", List.of(Map.of("token", "first")), "revision", 1)),
				Map.of("logprobs", Map.of("content", "opaque", "refusal", List.of(Map.of("token", "refused")))),
				Map.of("logprobs", nullValue("content")),
				Map.of("logprobs", Map.of("content", List.of(Map.of("token", "second")), "revision", 2)));
		for (Map<String, Object> first : extensions) {
			for (Map<String, Object> second : extensions) {
				for (Map<String, Object> third : extensions) {
					var incremental = new ExtensionMetadata.Merged(ExtensionMetadata.CHOICE, first);
					incremental.add(second);
					incremental.add(third);
					Map<String, Object> expected = incremental.snapshot();
					Choice start = toolFragment(0, 0, "call-0", "lookup", "{}");
					Flux<ChatCompletionChunk> source = Flux.just(
							chunk(new Choice(0, null, start.delta(), null, null, null, first)),
							chunk(new Choice(0, null, null, null, null, null, second)),
							chunk(new Choice(0, null, null, null, null, null, third)), chunk(finishChoice(0)));
					StepVerifier.create(ResponseMappers.aggregate(this.aggregator, source))
						.assertNext(merged -> assertThat(merged.choices().get(0).extensions()).isEqualTo(expected))
						.verifyComplete();
				}
			}
		}
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void boundedDemandAfterSubscriptionStillCollectsEveryToolFragment() {
		Flux<ChatCompletionChunk> source = Flux.just(chunk(textChoice(0, "Checking")),
				chunk(toolFragment(0, 0, "call-0", "lookup", "{")), chunk(toolFragment(0, 0, null, null, "}")),
				chunk(finishChoice(0)));
		StepVerifier.create(ResponseMappers.aggregate(this.aggregator, source), 1)
			.assertNext(value -> assertThat(value.choices().get(0).delta().content()).isEqualTo("Checking"))
			.thenRequest(1)
			.assertNext(value -> assertThat(value.choices().get(0).delta().toolCalls().get(0).function().arguments())
				.isEqualTo("{}"))
			.expectComplete()
			.verify(Duration.ofSeconds(2));
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void cancellationBeforeDemandCancelsTheSource() {
		TestPublisher<ChatCompletionChunk> source = TestPublisher.create();
		StepVerifier.create(ResponseMappers.aggregate(this.aggregator, source.flux()), 0).thenCancel().verify();
		source.assertCancelled();
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void subscriptionWithoutDemandRequestsNothingUpstream() {
		Subscription subscription = mock(Subscription.class);
		Flux<ChatCompletionChunk> source = Flux.from(subscriber -> subscriber.onSubscribe(subscription));
		BaseSubscriber<ChatCompletionChunk> downstream = new BaseSubscriber<>() {

			@Override
			protected void hookOnSubscribe(Subscription ignored) {
				// No initial demand. StepVerifier runs its script before the aggregator
				// subscribes upstream, so it cannot reach this zero-demand drain.
			}

		};
		ResponseMappers.aggregate(this.aggregator, source).subscribe(downstream);
		verifyNoInteractions(subscription);
		downstream.request(2);
		verify(subscription).request(2);
		downstream.cancel();
		verify(subscription).cancel();
		verifyNoMoreInteractions(subscription);
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void demandSaturatesWhileWaitingForTheUpstreamSubscription() {
		AtomicReference<Subscriber<? super ChatCompletionChunk>> upstream = new AtomicReference<>();
		Subscription subscription = mock(Subscription.class);
		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator, Flux.<ChatCompletionChunk>from(upstream::set)), 0)
			.thenRequest(Long.MAX_VALUE - 1)
			.thenRequest(10)
			.then(() -> {
				upstream.get().onSubscribe(subscription);
				upstream.get().onComplete();
			})
			.verifyComplete();
		verify(subscription).request(Long.MAX_VALUE);
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void missingFunctionsAndMixedIndexesPreserveSeparateCalls() {
		ObjectMapper mapper = new ObjectMapper();
		ChatCompletionChunk first = mapper.readValue("""
				{"choices":[{"delta":{"tool_calls":[{"index":7,"id":"first"},
				{"id":"second","function":{"name":"lookup","arguments":"{"}}]}}]}
				""", ChatCompletionChunk.class);
		ChatCompletionChunk next = mapper.readValue("""
				{"choices":[{"delta":{"tool_calls":[{"function":{"name":"lookup","arguments":"}"}},
				{"index":7,"function":{"name":"lookup","arguments":"{}"}},{"index":7},
				{"index":7,"function":{"name":"lookup"}},
				{"id":"third","function":{"name":"lookup"}},{"function":{"arguments":"{}"}},
				{"id":"fourth","function":{"name":"lookup","arguments":"{}"}}]}}]}
				""", ChatCompletionChunk.class);
		ChatCompletionChunk last = mapper.readValue("""
				{"choices":[{"finish_reason":"tool_calls"}]}
				""", ChatCompletionChunk.class);
		StepVerifier.create(ResponseMappers.aggregate(this.aggregator, Flux.just(first, next, last)))
			.assertNext(merged -> {
				assertThat(merged.choices().get(0).delta().toolCalls()).containsExactly(
						new ToolCall("first", null, new FunctionCall("lookup", "{}"), 7),
						new ToolCall("second", null, new FunctionCall("lookup", "{}"), null),
						new ToolCall("third", null, new FunctionCall("lookup", "{}"), null),
						new ToolCall("fourth", null, new FunctionCall("lookup", "{}"), null));
			})
			.verifyComplete();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@ParameterizedTest
	@ValueSource(strings = { "{\"choices\":[null]}",
			"{\"choices\":[{\"delta\":{\"tool_calls\":[null]},\"finish_reason\":\"tool_calls\"}]}",
			"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"id\":\"call-1\",\"function\":{\"name\":\"lookup\",\"arguments\":\"{}\"}}]},\"finish_reason\":\"tool_calls\"}]}" })
	void malformedChoicesFailWithProtocolErrorAndCancelUpstream(String json) {
		ChatCompletionChunk malformed = new ObjectMapper().readValue(json, ChatCompletionChunk.class);
		AtomicBoolean cancelled = new AtomicBoolean();
		Flux<ChatCompletionChunk> source = Flux.concat(Flux.just(malformed), Flux.never())
			.doOnCancel(() -> cancelled.set(true));
		StepVerifier.create(ResponseMappers.chatStream(ResponseMappers.aggregate(this.aggregator, source)))
			.expectError(OpenRouterProtocolException.class)
			.verify(Duration.ofSeconds(5));
		assertThat(cancelled).isTrue();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "synthetic_lookup" })
	void missingOrRepeatedNamesPreserveCompleteToolCalls(String initialName) {
		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator,
					Flux.just(chunk(toolFragment(0, 0, "call-0", initialName, "{\"key\":")),
							chunk(toolFragment(0, 1, "call-1", "other_lookup", "{}")),
							chunk(toolFragment(0, 0, null, "synthetic_lookup", "\"value\"}")),
							chunk(toolFragment(0, 0, null, initialName, null)), chunk(finishChoice(0)))))
			.assertNext(value -> assertThat(value.choices().get(0).delta().toolCalls()).containsExactly(
					new ToolCall("call-0", "function", new FunctionCall("synthetic_lookup", "{\"key\":\"value\"}"), 0),
					new ToolCall("call-1", "function", new FunctionCall("other_lookup", "{}"), 1)))
			.verifyComplete();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@ParameterizedTest
	@ValueSource(strings = { "lookup", "synthetic_lookup", "different_name" })
	void differingNonblankNamesFailWithoutEmittingPartialCalls(String laterName) {
		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator,
					Flux.just(chunk(toolFragment(0, 0, "call-0", "synthetic_", "{")),
							chunk(toolFragment(0, 0, null, laterName, "}")), chunk(finishChoice(0)))))
			.expectErrorMatches(error -> error instanceof OpenRouterProtocolException protocol
					&& protocol.getKind() == OpenRouterProtocolException.Kind.CONTRACT
					&& "/chat/completions".equals(protocol.getEndpoint())
					&& error.getMessage()
						.equals("Conflicting streamed tool-call function names; fragmented names are not supported"))
			.verify();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void completedToolCallRequiresUsableName(String name) {
		Choice fragment = toolFragment(0, 0, "call-0", name, "{}");
		// Check both a single terminal chunk and a separate finish chunk.
		for (Flux<ChatCompletionChunk> source : List.of(
				Flux.just(chunk(new Choice(0, null, fragment.delta(), "tool_calls", null))),
				Flux.just(chunk(fragment), chunk(finishChoice(0))))) {
			StepVerifier.create(ResponseMappers.aggregate(this.aggregator, source))
				.expectErrorMatches(error -> error instanceof OpenRouterProtocolException
						&& "OpenRouter response requires a nonblank tool call name".equals(error.getMessage()))
				.verify();
		}
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void missingToolCallIdUsesEmptySpringAiId() {
		ChatCompletionChunk response = new ObjectMapper().readValue(
				"""
						{"choices":[{"delta":{"tool_calls":[{"type":"function","function":{"name":"lookup","arguments":"{}"}}]},"finish_reason":"tool_calls"}]}
						""",
				ChatCompletionChunk.class);
		StepVerifier.create(ResponseMappers.chatStream(ResponseMappers.aggregate(this.aggregator, Flux.just(response))))
			.assertNext(mapped -> assertThat(mapped.getResult().getOutput().getToolCalls()).singleElement()
				.satisfies(call -> assertThat(call.id()).isEmpty()))
			.verifyComplete();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void supportedToolCallTerminatorsProduceExecutableCalls() {
		for (String reason : List.of("tool_calls", "function_call")) {
			StepVerifier
				.create(ResponseMappers
					.chatStream(
							ResponseMappers
								.aggregate(this.aggregator,
										Flux.just(chunk(toolFragment(0, 0, "call-0", "weather", "{}")),
												chunk(new Choice(0, null, null, reason, null))))))
				.assertNext(response -> {
					assertThat(response.hasToolCalls()).isTrue();
					assertThat(response.getResult().getMetadata().getFinishReason()).isEqualTo("TOOL_CALLS");
				})
				.verifyComplete();
		}
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void imageBearingToolFragmentsRetainMediaAndMatchSynchronousResponse(boolean imagesOnContinuation) {
		ContentPart firstImage = ContentPart.image("data:image/png;base64,AQID");
		ContentPart secondImage = ContentPart.image("data:image/png;base64,BAUG");
		List<ContentPart> firstImages = imagesOnContinuation ? null : List.of(firstImage);
		List<ContentPart> laterImages = imagesOnContinuation ? List.of(firstImage, secondImage) : List.of(secondImage);
		Choice first = new Choice(0, null, new Delta("assistant", "Checking ", "First ",
				List.of(new ToolCall("call-0", "function", new FunctionCall("weather", "{\"city\":"), 0)), firstImages),
				null, null);
		Choice continuation = new Choice(0, null,
				new Delta(null, "both.", "second.",
						List.of(new ToolCall(null, null, new FunctionCall(null, "\"Berlin\"}"), 0)), laterImages),
				null, null);
		Usage usage = new Usage(10, 5, 15, null, null, null, null, null, null);
		ChatCompletionChunk terminal = new ChatCompletionChunk("gen-1", CHUNK_OBJECT, 123L, MODEL, "openai",
				List.of(finishChoice(0)), usage, null);
		List<ToolCall> expectedTools = List.of(
				new ToolCall("call-0", "function", new FunctionCall("weather", "{\"city\":\"Berlin\"}"), 0),
				new ToolCall("call-1", "function", new FunctionCall("time", "{\"zone\":\"UTC\"}"), 1));
		ChatMessage message = new ChatMessage("assistant", "Checking both.", null, null, expectedTools,
				List.of(firstImage, secondImage), "First second.", null);
		ChatResponse synchronous = ResponseMappers.chat()
			.map(new ChatCompletionResponse("gen-1", "chat.completion", 123L, MODEL, "openai",
					List.of(new Choice(0, message, null, "tool_calls", "tool_calls")), usage));

		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator,
					Flux.just(chunk(first), chunk(toolFragment(0, 1, "call-1", "time", "{\"zone\":")),
							chunk(continuation), chunk(toolFragment(0, 1, null, null, "\"UTC\"}")), terminal)))
			.assertNext(merged -> {
				Choice choice = merged.choices().get(0);
				assertThat(choice.delta().images()).containsExactly(firstImage, secondImage);
				assertThat(choice.delta().content()).isEqualTo("Checking both.");
				assertThat(choice.delta().reasoning()).isEqualTo("First second.");
				assertThat(choice.delta().toolCalls()).containsExactlyElementsOf(expectedTools);
				assertThat(choice.finishReason()).isEqualTo("tool_calls");
				assertThat(merged.usage()).isEqualTo(usage);

				ChatResponse streamed = ResponseMappers.chunk(merged);
				assertThat(streamed.getResult().getOutput().getMedia()).hasSize(2)
					.allSatisfy(media -> assertThat(media.getMimeType()).isEqualTo(MimeTypeUtils.IMAGE_PNG));
				assertThat(streamed.getResult().getOutput().getMedia()).extracting(Media::getData)
					.containsExactly("data:image/png;base64,AQID", "data:image/png;base64,BAUG");
				// The chunk carries indexed parts; without the stream index they are the
				// parts of the blocking response.
				assertThat(AssistantMessage.builder()
					.parts(streamed.getResult().getOutput().getParts().stream().map(StreamingParts::strip).toList())
					.properties(streamed.getResult().getOutput().getMetadata())
					.build()).usingRecursiveComparison()
					.ignoringFieldsMatchingRegexes(".*media.*name")
					.isEqualTo(synchronous.getResult().getOutput());
				assertThat(streamed.getResult().getMetadata().getFinishReason()).isEqualTo("TOOL_CALLS")
					.isEqualTo(synchronous.getResult().getMetadata().getFinishReason());
				assertThat(streamed.getMetadata().getUsage()).isEqualTo(synchronous.getMetadata().getUsage());
			})
			.verifyComplete();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void usageWhileBufferedIsRetainedAfterToolCallTerminator() {
		var usage = new Usage(10, 5, 15, null, null, null, null, null, null);
		var usageChunk = new ChatCompletionChunk("gen-1", CHUNK_OBJECT, 123L, MODEL, "openai", List.of(), usage, null);
		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator, Flux
				.just(chunk(toolFragment(0, 0, "call-0", "weather", "{}")), usageChunk, chunk(finishChoice(0)))))
			.assertNext(value -> {
				assertThat(value.choices().get(0).finishReason()).isEqualTo("tool_calls");
				assertThat(value.usage()).isEqualTo(usage);
			})
			.verifyComplete();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void olderSharedUsageIsNotEmittedAfterANewerToolChoiceFinish() {
		List<ChatCompletionChunk> aggregated = ResponseMappers
			.aggregate(this.aggregator,
					Flux.just(
							chunk(toolFragment(0, 0, "call-0", "weather", "{}"),
									toolFragment(1, 0, "call-1", "weather", "{}")),
							snapshot(12, Map.of("revision", "old")),
							snapshot(15, Map.of("revision", "new"), finishChoice(0)), chunk(finishChoice(1))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).flatExtracting(ChatCompletionChunk::choices)
			.extracting(Choice::index)
			.containsExactly(0, 1);
		assertThat(totalTokens(aggregated)).containsExactly(15);
		assertThat(revisions(aggregated)).containsExactly("new");
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void newerSharedUsageStillReachesALaterToolChoiceFinish() {
		List<ChatCompletionChunk> aggregated = ResponseMappers
			.aggregate(this.aggregator,
					Flux.just(
							chunk(toolFragment(0, 0, "call-0", "weather", "{}"),
									toolFragment(1, 0, "call-1", "weather", "{}")),
							snapshot(12, Map.of("revision", "old"), finishChoice(0)),
							snapshot(15, Map.of("revision", "new")), chunk(finishChoice(1))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).flatExtracting(ChatCompletionChunk::choices)
			.extracting(Choice::index)
			.containsExactly(0, 1);
		assertThat(totalTokens(aggregated)).containsExactly(12, 15);
		assertThat(revisions(aggregated)).containsExactly("old", "new");
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void threeInterleavedToolChoicesEmitUsageAndExtensionsInArrivalOrder() {
		List<ChatCompletionChunk> aggregated = ResponseMappers.aggregate(this.aggregator,
				Flux.just(snapshot(9, Map.of("revision", "r1"), toolFragment(0, 0, "call-0", "weather", "{}"),
						toolFragment(1, 0, "call-1", "weather", "{}"), toolFragment(2, 0, "call-2", "weather", "{")),
						snapshot(11, Map.of("revision", "r2", "route", "b"), toolFragment(2, 0, null, null, "}")),
						snapshot(13, Map.of("revision", "r3"), finishChoice(0)), chunk(finishChoice(1)),
						snapshot(14, Map.of("revision", "r5")), chunk(finishChoice(2))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).flatExtracting(ChatCompletionChunk::choices)
			.extracting(Choice::index)
			.containsExactly(0, 1, 2);
		assertThat(aggregated.get(2).choices().get(0).delta().toolCalls().get(0).function().arguments())
			.isEqualTo("{}");
		assertThat(totalTokens(aggregated)).containsExactly(13, 14);
		assertThat(revisions(aggregated)).containsExactly("r3", "r5");
		assertThat(aggregated.get(2).extensions()).containsEntry("route", "b");
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void olderToolChoiceUsageIsNotEmittedAfterANewerTextChoice() {
		List<ChatCompletionChunk> aggregated = ResponseMappers.aggregate(this.aggregator, Flux.just(
				snapshot(5, Map.of("revision", "old"), textChoice(0, "Sunny"),
						toolFragment(1, 0, "call-1", "weather", "{}")),
				snapshot(15, Map.of("revision", "new"),
						new Choice(0, null, new Delta(null, ".", null, null), "stop", "stop")),
				chunk(finishChoice(1))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).flatExtracting(ChatCompletionChunk::choices)
			.extracting(Choice::index)
			.containsExactly(0, 0, 1);
		assertThat(totalTokens(aggregated)).containsExactly(5, 15);
		assertThat(revisions(aggregated)).containsExactly("old", "new");
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void passedThroughExtensionsRetainOnlyKeysThatCanSupersedeBufferedValues() throws Exception {
		var bounded = new OpenRouterStreamingToolCallAggregator(new ObjectMapper(), 1024, 2, Duration.ofHours(1));
		Object state = aggregationState(bounded);
		try {
			ReflectionTestUtils.invokeMethod(state, "accept", chunk(toolFragment(0, 0, "call-0", "lookup", "{}")));
			for (int index = 0; index < 10000; index++) {
				ChatCompletionChunk text = snapshot(index, Map.of("key" + index + "x".repeat(1024), index),
						textChoice(1, "text"));
				List<ChatCompletionChunk> emitted = ReflectionTestUtils.invokeMethod(state, "accept", text);
				assertThat(emitted).containsExactly(text);
			}
			assertThat(((Map<?, ?>) ReflectionTestUtils.getField(state, DELIVERED_EXTENSIONS)).size()).isZero();
			assertThat(ReflectionTestUtils.getField(state, "retainedChunks")).isEqualTo(1);
			assertThat((Long) ReflectionTestUtils.getField(state, "retainedBytes")).isLessThan(1024L);
			List<ChatCompletionChunk> finished = ReflectionTestUtils.invokeMethod(state, "accept",
					chunk(finishChoice(0)));
			assertThat(finished).hasSize(1);
			assertThat(finished.get(0).extensions()).isEmpty();
		}
		finally {
			ReflectionTestUtils.invokeMethod(state, "clear");
		}
	}

	private static Object aggregationState(OpenRouterStreamingToolCallAggregator aggregator) throws Exception {
		Class<?> stateType = Arrays.stream(OpenRouterStreamingToolCallAggregator.class.getDeclaredClasses())
			.filter(type -> type.getSimpleName().equals("AggregationState"))
			.findFirst()
			.orElseThrow();
		Constructor<?> constructor = stateType.getDeclaredConstructors()[0];
		constructor.setAccessible(true);
		return constructor.newInstance(aggregator, (Consumer<Throwable>) failure -> {
			throw new AssertionError(failure);
		});
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void extensionTrackingFollowsSharedAndNewlyBufferedChunksAndPrunesFinishedChoices() throws Exception {
		Object state = aggregationState(this.aggregator);
		try {
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(1, Map.of("first", "old"), toolFragment(0, 0, "call-0", "lookup", "{}")));
			ReflectionTestUtils.invokeMethod(state, "accept", snapshot(2, Map.of("shared", "old")));
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(3, Map.of("first", "new", "unbuffered", 3), textChoice(2, "text")));
			assertThat(((Map<?, ?>) ReflectionTestUtils.getField(state, DELIVERED_EXTENSIONS)).keySet())
				.isEqualTo(java.util.Set.of("first", "shared"));
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(4, Map.of("second", "old"), toolFragment(1, 0, "call-1", "lookup", "{}")));
			ReflectionTestUtils.invokeMethod(state, "accept", snapshot(5, Map.of("shared", "latest")));
			ReflectionTestUtils.invokeMethod(state, "accept", snapshot(6, Map.of("second", "new"), textChoice(2, ".")));
			List<ChatCompletionChunk> first = ReflectionTestUtils.invokeMethod(state, "accept", chunk(finishChoice(0)));
			assertThat(first).hasSize(1);
			assertThat(first.get(0).extensions()).containsExactlyEntriesOf(Map.of("shared", "latest"));
			assertThat(((Map<?, ?>) ReflectionTestUtils.getField(state, DELIVERED_EXTENSIONS)).keySet())
				.isEqualTo(java.util.Set.of("second", "shared"));
			List<ChatCompletionChunk> second = ReflectionTestUtils.invokeMethod(state, "accept",
					chunk(finishChoice(1)));
			assertThat(second).hasSize(1);
			assertThat(second.get(0).extensions()).containsExactlyEntriesOf(Map.of("shared", "latest"));
			assertThat((Map<?, ?>) ReflectionTestUtils.getField(state, DELIVERED_EXTENSIONS)).isEmpty();
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(7, Map.of("second", "fresh"), toolFragment(0, 0, "call-2", "lookup", "{}")));
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(8, Map.of("second", "newer"), textChoice(2, ".")));
			ReflectionTestUtils.invokeMethod(state, "clear");
			assertThat((Map<?, ?>) ReflectionTestUtils.getField(state, DELIVERED_EXTENSIONS)).isEmpty();
			ReflectionTestUtils.invokeMethod(state, "accept",
					snapshot(9, Map.of("second", "fresh"), toolFragment(0, 0, "call-3", "lookup", "{}")));
			List<ChatCompletionChunk> fresh = ReflectionTestUtils.invokeMethod(state, "accept", chunk(finishChoice(0)));
			assertThat(fresh.get(0).extensions()).containsExactlyEntriesOf(Map.of("second", "fresh"));
		}
		finally {
			ReflectionTestUtils.invokeMethod(state, "clear");
		}
	}

	private ChatCompletionChunk snapshot(int totalTokens, Map<String, Object> extensions, Choice... choices) {
		return new ChatCompletionChunk("gen-1", CHUNK_OBJECT, 123L, MODEL, "openai", List.of(choices),
				new Usage(null, null, totalTokens, null, null, null, null, null, null), null, extensions);
	}

	private static List<Integer> totalTokens(List<ChatCompletionChunk> chunks) {
		return chunks.stream()
			.map(ChatCompletionChunk::usage)
			.filter(Objects::nonNull)
			.map(Usage::totalTokens)
			.toList();
	}

	private static List<Object> revisions(List<ChatCompletionChunk> chunks) {
		return chunks.stream().map(chunk -> chunk.extensions().get("revision")).filter(Objects::nonNull).toList();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void interleavedChoicesCompleteIndependentlyAndKeepIndexedOrdering() {
		List<ChatCompletionChunk> aggregated = ResponseMappers
			.aggregate(this.aggregator,
					Flux.just(chunk(textChoice(1, "one "), textChoice(0, "zero ")),
							chunk(toolFragment(0, 0, "call-0", "weather", "{\"city\":")),
							chunk(toolFragment(1, 1, "call-1b", "time", "{\"zone\":")),
							chunk(toolFragment(1, 0, "call-1a", "weather", "{\"city\":")),
							chunk(toolFragment(0, 0, null, null, "\"Berlin\"}")), chunk(finishChoice(0)),
							chunk(toolFragment(1, 1, null, null, "\"UTC\"}")),
							chunk(toolFragment(1, 0, null, null, "\"Paris\"}")), chunk(finishChoice(1))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).hasSize(3);
		assertThat(aggregated.get(0).choices()).extracting(Choice::index).containsExactly(0, 1);
		assertThat(aggregated.get(0).choices()).extracting(choice -> choice.delta().content())
			.containsExactly("zero ", "one ");

		Choice choice0 = aggregated.get(1).choices().get(0);
		assertThat(choice0.index()).isZero();
		assertThat(choice0.delta().toolCalls().get(0).function().arguments()).isEqualTo("{\"city\":\"Berlin\"}");

		Choice choice1 = aggregated.get(2).choices().get(0);
		assertThat(choice1.index()).isEqualTo(1);
		assertThat(choice1.delta().toolCalls()).extracting(ToolCall::index).containsExactly(0, 1);
		assertThat(choice1.delta().toolCalls()).extracting(call -> call.function().arguments())
			.containsExactly("{\"city\":\"Paris\"}", "{\"zone\":\"UTC\"}");

		OpenRouterStreamingResponseMapper mapper = ResponseMappers.chatStreaming();
		assertThat(aggregated.stream()
			.map(chunk -> ResponseMappers.chunk(mapper, chunk))
			.map(ChatResponse::getResults)
			.map(generations -> generations.stream()
				.map(generation -> generation.getMetadata().<Integer>get("openrouter.choice_index"))
				.toList()))
			.containsExactly(List.of(0, 1), List.of(0), List.of(1));
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void inStreamErrorClearsEveryBufferedChoice() {
		ChatCompletionChunk error = new ChatCompletionChunk("gen-1", CHUNK_OBJECT, 123L, MODEL, "openai", List.of(),
				null, new ResponseError("upstream_error", "failed"));

		List<ChatCompletionChunk> aggregated = ResponseMappers
			.aggregate(this.aggregator,
					Flux.just(chunk(toolFragment(0, 0, "stale-0", "weather", "stale-0")),
							chunk(toolFragment(1, 0, "stale-1", "weather", "stale-1")), error,
							chunk(toolFragment(0, 0, "fresh", "weather", "fresh")), chunk(finishChoice(0))))
			.collectList()
			.block(Duration.ofSeconds(5));

		assertThat(aggregated).hasSize(2);
		assertThat(aggregated.get(0)).isSameAs(error);
		assertThat(aggregated.get(1).choices().get(0).delta().toolCalls().get(0).function().arguments())
			.isEqualTo("fresh");
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void reactiveErrorDiscardsIncompleteChoiceBuffers() {
		RuntimeException failure = new RuntimeException("stream failed");

		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator,
					Flux.concat(Flux.just(chunk(toolFragment(0, 0, "stale", "weather", "stale"))),
							Flux.error(failure))))
			.expectErrorSatisfies(error -> assertThat(error).isSameAs(failure))
			.verify(Duration.ofSeconds(5));
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void unexpectedCompletionNeverFlushesToolArguments() {
		for (String arguments : List.of("", "{", "{}")) {
			StepVerifier
				.create(ResponseMappers.aggregate(this.aggregator,
						Flux.just(chunk(toolFragment(0, 0, "call-0", "weather", arguments)))))
				.expectError(OpenRouterTruncatedResponseException.class)
				.verify();
		}
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void completedChoiceDoesNotAuthorizeAnotherChoice() {
		StepVerifier
			.create(ResponseMappers.aggregate(this.aggregator,
					Flux.just(chunk(toolFragment(0, 0, "call-0", "weather", "{}")),
							chunk(toolFragment(1, 0, "call-1", "weather", "{")), chunk(finishChoice(0)))))
			.assertNext(value -> assertThat(value.choices()).extracting(Choice::index).containsExactly(0))
			.expectError(OpenRouterTruncatedResponseException.class)
			.verify();
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void otherFinishReasonsDoNotAuthorizeToolCalls() {
		for (String reason : List.of("stop", "length", "content_filter")) {
			StepVerifier
				.create(ResponseMappers.aggregate(this.aggregator,
						Flux.just(chunk(toolFragment(0, 0, "call-0", "weather", "{}")),
								chunk(new Choice(0, null, null, reason, null)))))
				.expectError(OpenRouterTruncatedResponseException.class)
				.verify();
		}
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void cancellationReleasesStateBeforeAnotherSubscription() {
		AtomicInteger subscriptions = new AtomicInteger();
		AtomicBoolean firstSubscriptionCancelled = new AtomicBoolean();
		Flux<ChatCompletionChunk> source = Flux.defer(() -> {
			if (subscriptions.incrementAndGet() == 1) {
				return Flux.just(chunk(toolFragment(0, 0, "stale", "weather", "stale")))
					.concatWith(Flux.never())
					.doOnCancel(() -> firstSubscriptionCancelled.set(true));
			}
			return Flux.just(chunk(toolFragment(0, 0, "fresh", "weather", "fresh")), chunk(finishChoice(0)));
		});
		Flux<ChatCompletionChunk> aggregated = ResponseMappers.aggregate(this.aggregator, source);

		StepVerifier.create(aggregated).thenAwait(Duration.ofMillis(10)).thenCancel().verify(Duration.ofSeconds(5));
		assertThat(firstSubscriptionCancelled).isTrue();

		StepVerifier.create(aggregated).assertNext(chunk -> {
			String arguments = chunk.choices().get(0).delta().toolCalls().get(0).function().arguments();
			assertThat(arguments).isEqualTo("fresh");
		}).verifyComplete();
	}

	private ChatCompletionChunk chunk(Choice... choices) {
		return new ChatCompletionChunk("gen-1", CHUNK_OBJECT, 123L, MODEL, "openai", List.of(choices), null, null);
	}

	private Choice textChoice(int choiceIndex, String text) {
		return new Choice(choiceIndex, null, new Delta("assistant", text, null, null), null, null);
	}

	private Choice toolFragment(int choiceIndex, int toolIndex, String id, String name, String arguments) {
		ToolCall toolCall = new ToolCall(id, id != null ? "function" : null, new FunctionCall(name, arguments),
				toolIndex);
		return new Choice(choiceIndex, null, new Delta(id != null ? "assistant" : null, null, null, List.of(toolCall)),
				null, null);
	}

	private Choice finishChoice(int choiceIndex) {
		return new Choice(choiceIndex, null, new Delta(null, null, null, null), "tool_calls", "tool_calls");
	}

	@Tag("tools")
	@Tag("tools.stream-assembly")
	@Test
	void preservesChoiceErrorAndPartialOutputWhileToolCallChunksAreBuffered() {
		Choice toolCall = new Choice(0, null, new Delta("assistant", "partial ", null,
				List.of(new ToolCall("call-1", "function", new FunctionCall("lookup", "{"), 0))), null, null);
		ChoiceError error = new ChoiceError("503", "Provider failed during tool call",
				Map.of("error_type", "provider_unavailable"));
		// Deliberately omit finish_reason: the embedded error itself must close the
		// aggregation buffer.
		Choice failed = new Choice(0, null, new Delta(null, "output", null, null), null, null, error);
		ChatCompletionChunk first = chunk(toolCall);
		ChatCompletionChunk terminal = chunk(failed);
		OpenRouterStreamingResponseMapper mapper = ResponseMappers.chatStreaming();

		StepVerifier.create(ResponseMappers.chatStream(mapper, ResponseMappers.aggregate(Flux.just(first, terminal))))
			.expectErrorSatisfies(thrown -> {
				assertThat(thrown).isInstanceOf(OpenRouterTransientChoiceException.class);
				OpenRouterTransientChoiceException exception = (OpenRouterTransientChoiceException) thrown;
				assertThat(exception.getErrorDetails().partialOutput()).isEqualTo("partial output");
			})
			.verify();
	}

}
