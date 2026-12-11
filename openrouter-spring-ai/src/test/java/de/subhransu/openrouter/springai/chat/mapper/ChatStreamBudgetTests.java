package de.subhransu.openrouter.springai.chat.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.chat.errors.OpenRouterNonTransientChoiceException;
import de.subhransu.openrouter.springai.chat.errors.OpenRouterTransientChoiceException;
import de.subhransu.openrouter.springai.errors.OpenRouterLimitExceededException;
import de.subhransu.openrouter.springai.errors.OpenRouterLimitExceededException.Limit;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;
import tools.jackson.databind.ObjectMapper;

@Tag("streaming")
@Tag("streaming.limits")
class ChatStreamBudgetTests {

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final long DIAGNOSTIC = 4L * OpenRouterChoiceErrorExceptionFactory.MAX_DIAGNOSTIC_LENGTH;

	@ParameterizedTest
	@ValueSource(strings = { "{\"text\":\"é😀\\n\\t\\\"\",\"null\":null}",
			"{\"nested\":[{},[],null,false,1,1.25,{\"unknown\":\"value\"}]}",
			"{\"openrouter.reasoning_details\":[{\"type\":\"reasoning.encrypted\",\"data\":\"opaque\"}]}" })
	void concurrentBudgetsChargeTheSameBytesAsFreshMappers(String value) {
		Map<String, Object> metadata = JSON.readValue(value, new tools.jackson.core.type.TypeReference<>() {
		});
		long charge = new ObjectMapper().writeValueAsBytes(metadata).length;
		List<CompletableFuture<Void>> checks = java.util.stream.IntStream.range(0, 32)
			.mapToObj(index -> CompletableFuture.runAsync(() -> {
				ChatStreamBudget budget = new ChatStreamBudget(charge * 2, 1);
				budget.appendResponse(metadata);
				budget.appendResponse(metadata);
				assertThatThrownBy(() -> budget.appendResponse(metadata))
					.isInstanceOfSatisfying(OpenRouterLimitExceededException.class, error -> {
						assertThat(error.getLimit()).isEqualTo(Limit.CHAT_STATE_BYTES);
						assertThat(error.getConfiguredLimit()).isEqualTo(charge * 2);
						assertThat(error.getObservedValue()).isEqualTo(charge * 3);
					});
			}))
			.toList();
		checks.forEach(CompletableFuture::join);
	}

	@Test
	void acceptsExactUtf8BoundaryAndCancelsBeforeNextSnapshot() {
		ChatCompletionChunk chunk = chunk("{\"index\":0,\"delta\":{\"reasoning\":\"é😀\"}}");
		long charge = JSON.writeValueAsBytes(Map.of(ReasoningMetadata.REASONING, "é😀")).length;
		AtomicBoolean cancelled = new AtomicBoolean();
		var stream = ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC + charge * 2, 1),
				Flux.just(chunk, chunk, chunk).doOnCancel(() -> cancelled.set(true)));
		for (int subscription = 0; subscription < 2; subscription++) {
			cancelled.set(false);
			StepVerifier.create(stream)
				.assertNext(response -> assertThat(response.getResult().getOutput().getMetadata())
					.containsEntry(ReasoningMetadata.REASONING, "é😀"))
				.assertNext(response -> assertThat(response.getResult().getOutput().getMetadata())
					.containsEntry(ReasoningMetadata.REASONING, "é😀é😀"))
				.expectErrorSatisfies(error -> {
					assertThat(error).isInstanceOf(OpenRouterLimitExceededException.class);
					var limit = (OpenRouterLimitExceededException) error;
					assertThat(limit.getLimit()).isEqualTo(Limit.CHAT_STATE_BYTES);
					assertThat(limit.getConfiguredLimit()).isEqualTo(DIAGNOSTIC + charge * 2);
					assertThat(limit.getObservedValue()).isEqualTo(DIAGNOSTIC + charge * 3);
				})
				.verify();
			assertThat(cancelled).isTrue();
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "{\"index\":0,\"delta\":{\"reasoning\":\"x\"}}",
			"{\"index\":0,\"delta\":{\"reasoning_details\":[{\"type\":\"reasoning.encrypted\",\"data\":\"x\"}]}}",
			"{\"index\":0,\"delta\":{\"annotations\":[{\"opaque\":\"x\"}]}}",
			"{\"index\":0,\"delta\":{},\"logprobs\":{\"content\":[{\"token\":\"x\"}]}}" })
	void smallMetadataDeltasCannotBypassBudget(String choice) {
		AtomicBoolean cancelled = new AtomicBoolean();
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC + 256, 1),
					Flux.range(0, 1200).map(index -> chunk(choice)).doOnCancel(() -> cancelled.set(true))))
			.thenConsumeWhile(response -> true)
			.expectError(OpenRouterLimitExceededException.class)
			.verify();
		assertThat(cancelled).isTrue();
	}

	@Test
	void rootExtensionsAreChargedWithoutChoices() {
		var chunk = JSON.readValue("{\"choices\":[],\"opaque\":\"é\"}", ChatCompletionChunk.class);
		long charge = JSON.writeValueAsBytes(chunk.extensions()).length;
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(charge, 1), Flux.just(chunk, chunk)))
			.expectNextCount(1)
			.expectError(OpenRouterLimitExceededException.class)
			.verify();
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(100, 1), Flux.range(0, 100)
				.map(index -> JSON.readValue("{\"choices\":[],\"key" + index + "\":true}", ChatCompletionChunk.class))))
			.thenConsumeWhile(response -> true)
			.expectError(OpenRouterLimitExceededException.class)
			.verify();
	}

	@Test
	void boundsActiveChoicesAndReleasesFinishedChoices() {
		var first = chunk("{\"index\":0,\"delta\":{\"content\":\"a\"}}");
		var second = chunk("{\"index\":1,\"delta\":{\"content\":\"b\"}}");
		var finish = chunk("{\"index\":0,\"finish_reason\":\"stop\"}");
		var mapper = ResponseMappers.chatStreaming(DIAGNOSTIC, 1);
		StepVerifier.create(ResponseMappers.chatStream(mapper, Flux.just(first, second)))
			.expectNextCount(1)
			.expectErrorSatisfies(error -> assertThat(((OpenRouterLimitExceededException) error).getLimit())
				.isEqualTo(Limit.CHAT_STATE_CHOICES))
			.verify();
		StepVerifier.create(ResponseMappers.chatStream(mapper, Flux.just(first, finish, second)))
			.expectNextCount(3)
			.verifyComplete();
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC, 2), Flux.just(first, second)))
			.expectNextCount(1)
			.expectErrorSatisfies(error -> assertThat(((OpenRouterLimitExceededException) error).getLimit())
				.isEqualTo(Limit.CHAT_STATE_BYTES))
			.verify();
	}

	@Test
	void releasesReasoningChargesAndKeepsChoiceSnapshotsIsolated() {
		var first = chunk("{\"index\":0,\"delta\":{\"reasoning\":\"a\"}}");
		var second = chunk("{\"index\":1,\"delta\":{\"reasoning\":\"b\"}}");
		var finish = chunk("{\"index\":0,\"finish_reason\":\"stop\"}");
		long charge = JSON.writeValueAsBytes(Map.of(ReasoningMetadata.REASONING, "a")).length;
		var mapper = ResponseMappers.chatStreaming(2 * (DIAGNOSTIC + charge), 2);
		StepVerifier.create(ResponseMappers.chatStream(mapper, Flux.just(first, second, first)))
			.expectNextCount(2)
			.expectError(OpenRouterLimitExceededException.class)
			.verify();
		var secondFinished = chunk("{\"index\":1,\"delta\":{\"reasoning\":\"b\"},\"finish_reason\":\"stop\"}");
		var responses = ResponseMappers.chatStream(mapper, Flux.just(first, second, finish, secondFinished, first))
			.collectList()
			.block();
		assertThat(responses).hasSize(5);
		assertThat(responses.get(0).getResult().getOutput().getMetadata()).containsEntry(ReasoningMetadata.REASONING,
				"a");
		assertThat(responses.get(1).getResult().getOutput().getMetadata()).containsEntry(ReasoningMetadata.REASONING,
				"b");
		assertThat(responses.get(2).getResult().getOutput().getMetadata()).containsEntry(ReasoningMetadata.REASONING,
				"a");
		assertThat(responses.get(3).getResult().getOutput().getMetadata()).containsEntry(ReasoningMetadata.REASONING,
				"bb");
		assertThat(responses.get(4).getResult().getOutput().getMetadata()).containsEntry(ReasoningMetadata.REASONING,
				"a");
	}

	@Test
	void textRemainsIncrementalAndHonorsDemand() {
		AtomicBoolean cancelled = new AtomicBoolean();
		var chunk = chunk("{\"index\":0,\"delta\":{\"content\":\"hello\"}}");
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC, 1),
					Flux.range(0, 10000).map(index -> chunk).doOnCancel(() -> cancelled.set(true))), 0)
			.thenRequest(2000)
			.expectNextCount(2000)
			.thenCancel()
			.verify();
		assertThat(cancelled).isTrue();
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC, 1), Flux.just(chunk, chunk)))
			.assertNext(response -> assertThat(response.getResult().getOutput().getText()).isEqualTo("hello"))
			.assertNext(response -> assertThat(response.getResult().getOutput().getText()).isEqualTo("hello"))
			.verifyComplete();
	}

	@Test
	void providerFailurePreservesEarlierAndCurrentDiagnosticsBeforeExtensionAdmission() {
		var first = chunk("{\"index\":0,\"delta\":{\"content\":\"before \"}}");
		var failed = JSON.readValue("""
				{"opaque":"extension exceeding the remaining budget",
				 "choices":[{"index":0,"delta":{"content":"failure"},
				 "error":{"code":"502","message":"synthetic"}}]}
				""", ChatCompletionChunk.class);
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(DIAGNOSTIC, 1), Flux.just(first, failed)))
			.expectNextCount(1)
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOfSatisfying(
					OpenRouterTransientChoiceException.class,
					failure -> assertThat(failure.getErrorDetails().partialOutput()).isEqualTo("before failure")))
			.verify();
	}

	@ParameterizedTest
	@CsvSource({ "1,2,502", "4096,1,502", "1,2,400", "4096,1,400" })
	void providerFailureTakesPrecedenceOverByteAndChoiceLimits(long maxBytes, int maxChoices, int status) {
		var failed = JSON.readValue("""
				{"choices":[{"index":0,"delta":{"content":"sibling"}},
				 {"index":1,"delta":{"content":"partial"},"error":{"code":"%s","message":"synthetic"}}]}
				""".formatted(status), ChatCompletionChunk.class);
		AtomicBoolean cancelled = new AtomicBoolean();
		StepVerifier
			.create(ResponseMappers.chatStream(ResponseMappers.chatStreaming(maxBytes, maxChoices),
					Flux.just(failed).doOnCancel(() -> cancelled.set(true))))
			.expectError(status == 502 ? OpenRouterTransientChoiceException.class
					: OpenRouterNonTransientChoiceException.class)
			.verify();
		assertThat(cancelled).isTrue();
	}

	@Test
	void rejectsNonPositiveLimits() {
		assertThatThrownBy(() -> ResponseMappers.chatStreaming(0, 1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ResponseMappers.chatStreaming(1, 0)).isInstanceOf(IllegalArgumentException.class);
	}

	private static ChatCompletionChunk chunk(String choice) {
		return JSON.readValue("{\"choices\":[" + choice + "]}", ChatCompletionChunk.class);
	}

}
