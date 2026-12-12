package de.subhransu.openrouter.springai.chat.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import tools.jackson.databind.ObjectMapper;
import de.subhransu.openrouter.springai.api.dto.ResponsesContent;
import de.subhransu.openrouter.springai.api.dto.ResponsesOutputItem;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesResult;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ResponseError;
import de.subhransu.openrouter.springai.api.dto.Usage;
import de.subhransu.openrouter.springai.errors.OpenRouterTransientApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import org.junit.jupiter.api.Tag;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * Edge-case coverage for the beta Responses API mode: sync result shapes (multiple output
 * items, reasoning, function calls, failed/incomplete status, unknown item types, empty
 * output), stream event variants, and request-mapper message handling. Generic
 * chat-completions fixture work lives in the chat-completions fixture test class. The
 * baseline happy paths stay in {@code OpenRouterResponsesMapperTests}.
 */
class OpenRouterResponsesEdgeCaseMapperTests {

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final OpenRouterResponsesResponseMapper responseMapper = ResponseMappers.responses();

	private final OpenRouterResponsesStreamingResponseMapper streamingMapper = ResponseMappers.responsesStreaming();

	private final OpenRouterResponsesRequestMapper requestMapper = new OpenRouterResponsesRequestMapper(
			new ObjectMapper());

	private ResponsesResult result(String status, List<ResponsesOutputItem> output, Usage usage, ResponseError error) {
		return new ResponsesResult("resp-1", "response", 123L, "openai/gpt-5.4", status, output, usage, error);
	}

	private ResponsesOutputItem message(String text) {
		return new ResponsesOutputItem("item-msg", "message", "completed", "assistant",
				List.of(new ResponsesContent("output_text", text)));
	}

	private de.subhransu.openrouter.springai.chat.OpenRouterChatOptions options() {
		return de.subhransu.openrouter.springai.chat.OpenRouterChatOptions.builder().model("openai/gpt-5.4").build();
	}

	// ---------------------------------------------------------------------
	// Sync result edge cases
	// ---------------------------------------------------------------------

	@Tag("api")
	@Tag("api.response")
	@ParameterizedTest
	@ValueSource(strings = { "[null]", "[{\"type\":\"message\",\"content\":[null]}]",
			"[{\"type\":\"function_call\",\"name\":\"lookup\",\"arguments\":\"{}\"}]",
			"[{\"type\":\"function_call\",\"call_id\":\"call-1\",\"name\":\"\",\"arguments\":\"{\\\"job\\\":\\\"a\\\"}{\\\"job\\\":\\\"b\\\"}\"}]",
			"[{\"type\":\"function_call\",\"call_id\":\" \",\"name\":\"lookup\",\"arguments\":\"{}\"}]" })
	void malformedOutputFailsConsistentlyInSyncAndStreaming(String output) {
		String json = "{\"status\":\"completed\",\"output\":" + output + "}";
		ResponsesResult response = this.objectMapper.readValue(json, ResponsesResult.class);
		assertThatThrownBy(() -> this.responseMapper.map(response)).isInstanceOf(OpenRouterProtocolException.class);
		ResponsesStreamEvent event = this.objectMapper
			.readValue("{\"type\":\"response.completed\",\"response\":" + json + "}", ResponsesStreamEvent.class);
		StepVerifier.create(this.streamingMapper.map(Flux.just(event)))
			.expectError(OpenRouterProtocolException.class)
			.verify();
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void concatenatesTextAcrossMultipleMessageOutputItems() {
		ChatResponse mapped = this.responseMapper
			.map(result("completed", List.of(message("Hello "), message("world")), null, null));

		assertThat(mapped.getResult().getOutput().getText()).isEqualTo("Hello world");
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void ignoresReasoningOutputItemsWhenBuildingText() {
		ResponsesOutputItem reasoning = new ResponsesOutputItem("item-r", "reasoning", "completed", "assistant",
				List.of(new ResponsesContent("reasoning_text", "internal thoughts")));
		ChatResponse mapped = this.responseMapper
			.map(result("completed", List.of(reasoning, message("final")), null, null));

		// Only message-type items contribute to the visible answer.
		assertThat(mapped.getResult().getOutput().getText()).isEqualTo("final");
	}

	@Tag("tools")
	@Tag("tools.calls")
	@Test
	void mapsFunctionCallOutputItemsToToolCalls() {
		ResponsesOutputItem functionCall = new ResponsesOutputItem("item-fc", "function_call", "completed", null, null,
				"call-1", "get_weather", "{\"city\":\"Berlin\"}", null);
		ChatResponse mapped = this.responseMapper.map(result("completed", List.of(functionCall), null, null));

		assertThat(mapped.hasToolCalls()).isTrue();
		assertThat(mapped.getResult().getMetadata().getFinishReason()).isEqualTo("TOOL_CALLS");
		assertThat(mapped.getResult().getOutput().getToolCalls().get(0).id()).isEqualTo("call-1");
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void failedStatusRaisesApiExceptionWithStructuredError() {
		assertThatThrownBy(() -> this.responseMapper.map(result("failed", List.of(), null,
				new ResponseError("server_error", "model crashed\r\nforged\u001B[31m Bearer response-secret"))))
			.isInstanceOfSatisfying(OpenRouterTransientApiException.class, exception -> {
				assertThat(exception.getMessage()).isEqualTo(
						"OpenRouter responses request failed in /responses with status 500 INTERNAL_SERVER_ERROR, category PROVIDER_UNAVAILABLE");
				assertThat(exception.getErrorDetails().code()).isEqualTo("server_error");
				assertThat(exception.getStatusCode().value()).isEqualTo(500);
				assertThat(exception.getEndpoint()).isEqualTo("/responses");
				assertThat(exception.getRetryAfter()).isNull();
				assertThat(exception.getErrorDetails().message())
					.isEqualTo("model crashed forged [31m Bearer [REDACTED]");
				assertThat(exception.getResponseBody()).doesNotContain("\r", "\n", "\u001B", "response-secret");
			});
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void streamErrorEventUsesTheSameDiagnosticPolicy() throws Exception {
		ResponsesStreamEvent event = streamEvent("""
				{ "type": "response.failed.error",
				  "error": {"code":"server_error","message":"line one\\r\\nline two Bearer response-stream-secret"} }
				""");

		assertThatThrownBy(() -> ResponseMappers.responsesEvent(this.streamingMapper, event))
			.isInstanceOfSatisfying(OpenRouterTransientApiException.class, exception -> {
				assertThat(exception.getMessage()).isEqualTo(
						"OpenRouter responses stream failed in /responses with status 500 INTERNAL_SERVER_ERROR, category PROVIDER_UNAVAILABLE");
				assertThat(exception.getErrorDetails().message()).isEqualTo("line one line two Bearer [REDACTED]");
				assertThat(exception.getResponseBody()).doesNotContain("\r", "\n", "response-stream-secret");
			});
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void incompleteStatusMapsToIncompleteFinishReason() {
		ChatResponse mapped = this.responseMapper.map(result("incomplete", List.of(message("partial")), null, null));

		// "incomplete" is unknown to the finish-reason normalizer, so it passes through.
		assertThat(mapped.getResult().getMetadata().getFinishReason()).isEqualTo("incomplete");
		assertThat(mapped.getResult().getOutput().getText()).isEqualTo("partial");
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void unknownOutputItemTypeContributesNoText() {
		ResponsesOutputItem unknown = new ResponsesOutputItem("item-x", "web_search_call", "completed", null,
				List.of(new ResponsesContent("output_text", "should be ignored")), null, null, null, null);
		ChatResponse mapped = this.responseMapper
			.map(result("completed", List.of(unknown, message("kept")), null, null));

		assertThat(mapped.getResult().getOutput().getText()).isEqualTo("kept");
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void outputItemWithMissingOptionalFieldsDoesNotFail() {
		ResponsesOutputItem sparse = new ResponsesOutputItem(null, "message", null, null, null);
		ChatResponse mapped = this.responseMapper.map(result("completed", List.of(sparse), null, null));

		assertThat(mapped.getResult().getOutput().getText()).isEmpty();
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void nullOutputArrayFailsValidation() {
		assertThatThrownBy(() -> this.responseMapper.map(result("completed", null, null, null)))
			.isInstanceOf(OpenRouterProtocolException.class);
	}

	@Tag("api")
	@Tag("api.response")
	@Test
	void emptyOutputArrayMapsToEmptyText() {
		ChatResponse mapped = this.responseMapper.map(result("completed", List.of(), null, null));

		assertThat(mapped.getResult().getOutput().getText()).isEmpty();
	}

	// ---------------------------------------------------------------------
	// Stream event variants
	// ---------------------------------------------------------------------

	@Tag("api")
	@Tag("api.reasoning")
	@Test
	void mapsReasoningTextDeltaUnderReasoningMetadata() throws Exception {
		ChatResponse mapped = ResponseMappers.responsesEvent(this.streamingMapper, streamEvent("""
				{ "type": "response.reasoning_text.delta", "delta": "thinking" }
				"""));

		assertThat(mapped.getResult().getOutput().getText()).isEmpty();
		assertThat(mapped.getResult().getMetadata().<String>get("openrouter.reasoning")).isEqualTo("thinking");
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void mapsIncompleteStreamEventToReasonFromDetails() throws Exception {
		ChatResponse mapped = ResponseMappers.responsesEvent(this.streamingMapper, streamEvent(
				"""
						{
						  "type": "response.incomplete",
						  "response": {"status": "incomplete", "output": [], "incomplete_details": {"reason": "max_output_tokens"}}
						}
						"""));

		// max_output_tokens normalizes to LENGTH.
		assertThat(mapped.getResult().getMetadata().getFinishReason()).isEqualTo("LENGTH");
	}

	@Tag("streaming")
	@Tag("streaming.aggregation")
	@Test
	void unknownStreamEventTypeIsANoOp() throws Exception {
		ChatResponse mapped = ResponseMappers.responsesEvent(this.streamingMapper, streamEvent("""
				{ "type": "response.some_future_event", "data": 123 }
				"""));

		assertThat(mapped.getResult().getOutput().getText()).isEmpty();
		assertThat(mapped.getResult().getMetadata().getFinishReason()).isNull();
		assertThat(mapped.hasToolCalls()).isFalse();
	}

	@Tag("observability")
	@Tag("observability.usage")
	@Test
	void completedEventExtractsUsageAndIdentity() throws Exception {
		ChatResponse mapped = ResponseMappers.responsesEvent(this.streamingMapper, streamEvent("""
				{
				  "type": "response.completed",
				  "response": {
				    "id": "resp-9",
				    "model": "openai/gpt-5.4",
				    "status": "completed",
				    "output": [],
				    "usage": {"input_tokens": 3, "output_tokens": 4, "total_tokens": 7}
				  }
				}
				"""));

		assertThat(mapped.getMetadata().getId()).isEqualTo("resp-9");
		assertThat(mapped.getMetadata().getUsage().getTotalTokens()).isEqualTo(7);
	}

	// ---------------------------------------------------------------------
	// Request mapper message handling
	// ---------------------------------------------------------------------

	@Tag("api")
	@Tag("api.request")
	@Test
	void allSystemPromptProducesInstructionsAndEmptyInput() {
		ResponsesRequest request = this.requestMapper.map(List.of(new SystemMessage("only system")), options(), false,
				List.of());

		assertThat(request.instructions()).isEqualTo("only system");
		assertThat((List<?>) request.input()).isEmpty();
	}

	@Tag("tools")
	@Tag("tools.calls")
	@Test
	void assistantMessageWithToolCallsOnlyMapsToFunctionCallItem() {
		AssistantMessage toolOnly = AssistantMessage.builder()
			.content("")
			.toolCalls(List.of(new AssistantMessage.ToolCall("call-1", "function", "get_weather", "{}")))
			.build();
		ResponsesRequest request = this.requestMapper.map(List.of(new UserMessage("hi"), toolOnly), options(), false,
				List.of());

		List<?> input = (List<?>) request.input();
		// user message + one function_call item, no empty assistant text message.
		assertThat(input).hasSize(2);
		assertThat(input.get(1)).isInstanceOf(de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCall.class);
	}

	@Tag("api")
	@Tag("api.request")
	@Test
	void assistantMessageWithNeitherTextNorToolsContributesNothing() {
		AssistantMessage empty = AssistantMessage.builder().content("").build();
		List<Message> messages = List.of(new UserMessage("hi"), empty);

		ResponsesRequest request = this.requestMapper.map(messages, options(), false, List.of());

		// The empty assistant turn adds no input item; only the user message remains.
		assertThat((List<?>) request.input()).hasSize(1);
	}

	private ResponsesStreamEvent streamEvent(String json) throws Exception {
		return this.objectMapper.readValue(json, ResponsesStreamEvent.class);
	}

}
