package de.subhransu.openrouter.springai.chat.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.subhransu.openrouter.springai.api.OpenRouterApi;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.chat.OpenRouterChatModel;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import de.subhransu.openrouter.springai.errors.OpenRouterDiagnosticSanitizer;
import de.subhransu.openrouter.springai.errors.OpenRouterLimitExceededException;
import de.subhransu.openrouter.springai.errors.OpenRouterLimitExceededException.Limit;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tools.jackson.databind.ObjectMapper;

@Tag("streaming")
class ResponsesStreamLimitsTests {

	// Wall-clock bound: these sources never complete, so a lost limit must fail instead
	// of hanging.
	private static final Duration VERIFY_TIMEOUT = Duration.ofSeconds(10);

	private static final String REASONING_DELTA = "response.reasoning_text.delta";

	private static final String TEXT_DELTA = "response.output_text.delta";

	private final ObjectMapper json = new ObjectMapper();

	private final ResponsesStreamEvent done = event("""
			{"type":"response.completed","response":{"status":"completed","output":[]}}
			""");

	@Tag("streaming.limits")
	@ParameterizedTest
	@ValueSource(strings = { REASONING_DELTA, "response.reasoning_summary_text.delta",
			"response.function_call_arguments.delta", "response.refusal.delta", TEXT_DELTA })
	void manySmallFragmentsRespectExactByteBoundary(String type) {
		ResponsesStreamEvent fragment = new ResponsesStreamEvent(type, "é", null, null, null);
		var terminal = TEXT_DELTA.equals(type) ? textDone(fragment.delta().repeat(10)) : this.done;
		long bytes = 10L * this.json.writeValueAsBytes(fragment).length + this.json.writeValueAsBytes(terminal).length;
		Flux<ResponsesStreamEvent> events = Flux.range(0, 10).map(i -> fragment).concatWithValues(terminal);
		StepVerifier.create(mapper(bytes, 11).map(events)).expectNextCount(11).verifyComplete();
		StepVerifier.create(mapper(bytes - 1, 11).map(events))
			.expectNextCount(10)
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_BYTES, bytes - 1))
			.verify();
	}

	@Tag("streaming.limits")
	@Test
	void chunksIncludeTextAndKeepalives() {
		var fragment = new ResponsesStreamEvent(REASONING_DELTA, "a", null, null, null);
		var ping = new ResponsesStreamEvent("ping", null, null, null, null);
		Flux<ResponsesStreamEvent> events = Flux.just(new ResponsesStreamEvent(TEXT_DELTA, "a", null, null, null),
				fragment, ping, textDone("a"));
		StepVerifier.create(mapper(10000, 4).map(events)).expectNextCount(4).verifyComplete();
		StepVerifier.create(mapper(10000, 3).map(events))
			.expectNextCount(3)
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_CHUNKS, 3))
			.verify();
	}

	@Tag("streaming.limits")
	@Test
	void terminalSnapshotCannotBypassItemLimitOrReleaseTools() {
		var terminal = event("""
				{"type":"response.completed","response":{"status":"completed","output":[
				{"type":"reasoning","id":"r1","encrypted_content":"synthetic"},
				{"type":"function_call","call_id":"c1","name":"lookup","arguments":"{}"}]}}
				""");
		StepVerifier.create(mapper(10000, 1).map(Flux.just(terminal)))
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_ITEMS, 1))
			.verify();
		StepVerifier.create(mapper(10000, 2).map(Flux.just(terminal))).assertNext(response -> {
			assertThat(response.getResult().getOutput().getToolCalls()).hasSize(1);
			assertThat(response.getResult().getOutput().getMetadata().get("openrouter.responses.output_items"))
				.isEqualTo(terminal.response().output());
		}).verifyComplete();
	}

	@Tag("streaming.limits")
	@Test
	void manyDoneItemsAndLargeUnfinishedCallAreBounded() {
		var item = event("""
				{"type":"response.output_item.done","item":{"type":"reasoning","id":"r1"}}
				""");
		StepVerifier.create(mapper(10000, 3).map(Flux.range(0, 4).map(i -> item)))
			.expectNextCount(3)
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_CHUNKS, 3))
			.verify();
		var argument = new ResponsesStreamEvent("response.function_call_arguments.delta", "x".repeat(2048), null, null,
				null);
		StepVerifier.create(mapper(1024, 10).map(Flux.just(argument)))
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_BYTES, 1024))
			.verify();
	}

	@Tag("streaming.limits")
	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void absoluteDeadlineCancelsSilentOrActiveUpstream(boolean keepalives) {
		AtomicBoolean cancelled = new AtomicBoolean();
		StepVerifier.withVirtualTime(() -> {
			Flux<ResponsesStreamEvent> tail = keepalives ? Flux.interval(Duration.ofSeconds(1))
				.map(i -> new ResponsesStreamEvent("ping", null, null, null, null)) : Flux.never();
			return mapper(10000, 100).map(
					Flux.just(new ResponsesStreamEvent("response.function_call_arguments.delta", "{", null, null, null))
						.concatWith(tail)
						.doOnCancel(() -> cancelled.set(true)));
		})
			.expectNextCount(1)
			.thenAwait(Duration.ofSeconds(5))
			.thenConsumeWhile(response -> true)
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_DURATION, 5000))
			.verify(VERIFY_TIMEOUT);
		assertThat(cancelled).isTrue();
	}

	@Tag("streaming.lifecycle")
	@Test
	void cancellationFailureAndCompletionDoNotContaminateOtherSubscriptions() {
		var mapper = mapper(10000, 2);
		var fragment = new ResponsesStreamEvent(REASONING_DELTA, "synthetic", null, null, null);
		var stream = mapper.map(Flux.just(fragment, this.done));
		StepVerifier.create(stream).expectNextCount(1).thenCancel().verify();
		StepVerifier
			.create(mapper.map(Flux.just(fragment).concatWith(Mono.error(new IllegalStateException("synthetic")))))
			.expectNextCount(1)
			.expectError(IllegalStateException.class)
			.verify();
		StepVerifier.create(Flux.merge(stream, stream)).expectNextCount(4).verifyComplete();
	}

	@Tag("streaming.limits")
	@Test
	void deadlineStartsWithStateAndTerminalCompletionCancelsUpstream() {
		AtomicBoolean cancelled = new AtomicBoolean();
		StepVerifier
			.withVirtualTime(() -> mapper(10000, 10)
				.map(Flux.just(new ResponsesStreamEvent(TEXT_DELTA, "synthetic", null, null, null))
					.concatWith(Mono.delay(Duration.ofSeconds(1))
						.map(ignored -> new ResponsesStreamEvent(REASONING_DELTA, "reasoning", null, null, null)))
					.concatWithValues(textDone("synthetic"))
					.concatWith(Flux.never())
					.doOnCancel(() -> cancelled.set(true))))
			.expectNextCount(1)
			.thenAwait(Duration.ofSeconds(1))
			.expectNextCount(2)
			.thenAwait(Duration.ofMillis(50))
			.expectComplete()
			.verify(VERIFY_TIMEOUT);
		assertThat(cancelled).isTrue();
	}

	@Tag("streaming.limits")
	@Test
	void terminalEventDisarmsDeadlineWhileDrainingUpstreamCompletion() {
		StepVerifier
			.withVirtualTime(() -> new OpenRouterResponsesStreamingResponseMapper(this.json, 10000, 10,
					Duration.ofMillis(10), OpenRouterDiagnosticSanitizer.keyless())
				.map(Flux
					.just(new ResponsesStreamEvent(TEXT_DELTA, "synthetic", null, null, null), textDone("synthetic"))
					.concatWith(Mono.delay(Duration.ofMillis(25)).thenMany(Flux.empty()))))
			.expectNextCount(2)
			.thenAwait(Duration.ofMillis(25))
			.expectComplete()
			.verify(VERIFY_TIMEOUT);
	}

	@Tag("streaming.limits")
	@Test
	void upstreamErrorAfterTerminalEventDoesNotFailCompletedResponse() {
		StepVerifier
			.create(mapper(10000, 10).map(Flux
				.just(new ResponsesStreamEvent(TEXT_DELTA, "synthetic", null, null, null), textDone("synthetic"))
				.concatWith(Flux.error(new IllegalStateException("post-terminal failure")))))
			.expectNextCount(2)
			.expectComplete()
			.verify(VERIFY_TIMEOUT);
	}

	@Tag("streaming.lifecycle")
	@Test
	void overlappingSubscriptionsRetainIndependentReasoning() {
		StepVerifier.withVirtualTime(() -> {
			var mapper = mapper(10000, 3);
			var events = Flux
				.just(new ResponsesStreamEvent(REASONING_DELTA, "a", null, null, null),
						new ResponsesStreamEvent(REASONING_DELTA, "b", null, null, null), this.done)
				.delayElements(Duration.ofSeconds(1));
			var responses = mapper.map(events)
				.map(response -> response.getResult().getOutput().getMetadata().get("openrouter.reasoning"));
			return Flux.merge(responses, responses);
		}).thenAwait(Duration.ofSeconds(3)).expectNext("a", "a", "b", "b", "ab", "ab").verifyComplete();
	}

	@Tag("streaming.limits")
	@Test
	void modelBuilderAppliesLimitsToResponses() {
		OpenRouterApi api = mock(OpenRouterApi.class);
		when(api.responsesStream(any()))
			.thenReturn(Flux.just(new ResponsesStreamEvent(REASONING_DELTA, "synthetic", null, null, null), this.done));
		var model = OpenRouterChatModel.builder().openRouterApi(api).toolCallAggregationMaxChunks(1).build();
		var options = OpenRouterChatOptions.builder()
			.model("synthetic")
			.requestMode(OpenRouterRequestMode.RESPONSES)
			.build();
		StepVerifier.create(model.stream(new Prompt("synthetic", options)))
			.expectNextCount(1)
			.expectErrorSatisfies(error -> assertLimit(error, Limit.RESPONSES_STATE_CHUNKS, 1))
			.verify();
	}

	@Tag("streaming.limits")
	@Test
	void modelBuilderResponsesStreamLimitsOverrideToolCallAggregationDefaults() {
		OpenRouterApi api = mock(OpenRouterApi.class);
		var delta = new ResponsesStreamEvent(TEXT_DELTA, "abcdefgh", null, null, null);
		when(api.responsesStream(any())).thenReturn(Flux.just(delta, delta, delta, textDone("abcdefgh".repeat(3))));
		var model = OpenRouterChatModel.builder()
			.openRouterApi(api)
			.toolCallAggregationMaxChunks(1)
			.toolCallAggregationMaxBytes(16)
			.toolCallAggregationMaxDuration(Duration.ofMillis(1))
			.responsesStreamMaxChunks(4)
			.responsesStreamMaxBytes(10_000)
			.responsesStreamMaxDuration(Duration.ofSeconds(5))
			.build();
		var options = OpenRouterChatOptions.builder()
			.model("synthetic")
			.requestMode(OpenRouterRequestMode.RESPONSES)
			.build();
		StepVerifier.create(model.stream(new Prompt("synthetic", options))).expectNextCount(4).verifyComplete();
	}

	@Tag("streaming.limits")
	@Test
	void rejectsInvalidLimits() {
		assertThatThrownBy(() -> mapper(0, 1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> mapper(1, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new OpenRouterResponsesStreamingResponseMapper(this.json, 1, 1, Duration.ZERO,
				OpenRouterDiagnosticSanitizer.keyless()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private OpenRouterResponsesStreamingResponseMapper mapper(long bytes, int chunks) {
		return new OpenRouterResponsesStreamingResponseMapper(this.json, bytes, chunks, Duration.ofSeconds(5),
				OpenRouterDiagnosticSanitizer.keyless());
	}

	private ResponsesStreamEvent textDone(String text) {
		return event("""
				{"type":"response.completed","response":{"status":"completed","output":[
				{"type":"message","content":[{"type":"output_text","text":%s}]}]}}
				""".formatted(this.json.writeValueAsString(text)));
	}

	private ResponsesStreamEvent event(String json) {
		return this.json.readValue(json, ResponsesStreamEvent.class);
	}

	private void assertLimit(Throwable error, Limit limit, long configured) {
		assertThat(error).isInstanceOfSatisfying(OpenRouterLimitExceededException.class, failure -> {
			assertThat(failure.getLimit()).isEqualTo(limit);
			assertThat(failure.getConfiguredLimit()).isEqualTo(configured);
			assertThat(failure.getObservedValue()).isGreaterThanOrEqualTo(configured);
			assertThat(failure.getEndpoint()).isEqualTo("/responses");
		});
	}

}
