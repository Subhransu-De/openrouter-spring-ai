package de.subhransu.openrouter.springai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.subhransu.openrouter.springai.chat.OpenRouterChatModel;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import org.springframework.ai.chat.prompt.Prompt;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ChatMessage;
import de.subhransu.openrouter.springai.api.dto.ImagesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.errors.OpenRouterInBandErrorException;
import de.subhransu.openrouter.springai.errors.OpenRouterHttpFailure;
import de.subhransu.openrouter.springai.errors.OpenRouterErrorCategory;
import de.subhransu.openrouter.springai.errors.OpenRouterNonTransientApiException;
import de.subhransu.openrouter.springai.errors.OpenRouterTransientApiException;
import de.subhransu.openrouter.springai.errors.OpenRouterTruncatedResponseException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import reactor.core.publisher.Flux;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wire-contract tests for the streaming {@link OpenRouterApi} surface. They pin the
 * endpoint each stream method targets and assert mid-stream provider failures surface as
 * {@link OpenRouterHttpFailure} with status and body preserved. Model-level dispatch
 * (which mode picks which method, and {@code stream=true} on the request) is covered in
 * {@code OpenRouterChatModelStreamingTests}.
 */
class OpenRouterApiStreamingContractTests {

	/**
	 * Captures the outgoing {@link ClientRequest} and replays a canned SSE body, so tests
	 * can assert which URI the stream method targeted.
	 */
	private Capture capturingApi(HttpStatus status, String contentType, String body) {
		return capturingApi(status, contentType, body, new ObjectMapper());
	}

	private Capture capturingApi(HttpStatus status, String contentType, String body, ObjectMapper objectMapper) {
		AtomicReference<ClientRequest> captured = new AtomicReference<>();
		ExchangeFunction exchange = request -> {
			captured.set(request);
			return Mono.just(ClientResponse.create(status).header("Content-Type", contentType).body(body).build());
		};
		OpenRouterApi api = OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl("https://openrouter.test/api/v1")
			.objectMapper(objectMapper)
			.webClientBuilder(WebClient.builder().exchangeFunction(exchange))
			.build();
		return new Capture(api, captured);
	}

	private static final String DONE_ONLY_SSE = "data: [DONE]\n\n";

	private static final String RESPONSES_COMPLETED_SSE = "data: {\"type\":\"response.completed\"}\n\n";

	private ChatCompletionRequest chatRequest() {
		return ChatCompletionRequest.builder()
			.model("openai/gpt-5.4-mini")
			.messages(List.of(new ChatMessage("user", "hello", null, null, null)))
			.stream(true)
			.build();
	}

	private ResponsesRequest responsesRequest() {
		return ResponsesRequest.builder()
			.model("openai/gpt-5.4")
			.input("hello")
			.maxOutputTokens(128)
			.stream(true)
			.build();
	}

	private ImagesRequest imagesRequest() {
		return new ImagesRequest("openai/gpt-image-1", "draw a circle", null, null, null, null, null, null, null, null,
				null, null, null, null);
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void chatCompletionStreamTargetsChatCompletionsEndpoint() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);

		capture.api().chatCompletionStream(chatRequest()).blockLast(Duration.ofSeconds(5));

		assertThat(capture.request().get().url().getPath()).endsWith("/chat/completions");
		assertThat(capture.request().get().headers().getAccept()).contains(MediaType.TEXT_EVENT_STREAM);
	}

	@Tag("api")
	@Tag("api.extensions")
	@Test
	void emptyStreamExtensionsRetainNullQueriesAndRejectMutation() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"synthetic\"}}]}\n\n" + DONE_ONLY_SSE);
		StepVerifier.create(capture.api().chatCompletionStream(chatRequest())).assertNext(chunk -> {
			var choice = chunk.choices().get(0);
			for (var extensions : List.of(chunk.extensions(), choice.extensions(), choice.delta().extensions())) {
				assertThat(extensions).isEmpty();
				assertThat(extensions.containsKey(null)).isFalse();
				assertThat(extensions.get(null)).isNull();
				assertThatThrownBy(() -> extensions.remove("absent")).isInstanceOf(UnsupportedOperationException.class);
			}
		}).verifyComplete();
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void responsesStreamTargetsResponsesEndpoint() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, RESPONSES_COMPLETED_SSE);

		capture.api().responsesStream(responsesRequest()).blockLast(Duration.ofSeconds(5));

		assertThat(capture.request().get().url().getPath()).endsWith("/responses");
		assertThat(capture.request().get().headers().getAccept()).contains(MediaType.TEXT_EVENT_STREAM);
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void streamsSendCustomHeadersNextToTheClientHeaders() {
		Capture chat = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);
		chat.api()
			.chatCompletionStream(chatRequest(), Map.of("X-Request-Tag", "run-7"))
			.blockLast(Duration.ofSeconds(5));
		Capture responses = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, RESPONSES_COMPLETED_SSE);
		responses.api()
			.responsesStream(responsesRequest(), Map.of("X-Request-Tag", "run-8"))
			.blockLast(Duration.ofSeconds(5));

		HttpHeaders chatHeaders = chat.request().get().headers();
		assertThat(chatHeaders.getFirst("X-Request-Tag")).isEqualTo("run-7");
		assertThat(chatHeaders.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer test-key");
		assertThat(chatHeaders.getAccept()).containsExactly(MediaType.TEXT_EVENT_STREAM);
		assertThat(responses.request().get().headers().getFirst("X-Request-Tag")).isEqualTo("run-8");
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void aStreamRejectsAHeaderThatTheClientSetsWithoutSendingIt() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);

		assertThatThrownBy(
				() -> capture.api().chatCompletionStream(chatRequest(), Map.of("authorization", "Bearer other-key")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining("other-key");
		assertThat(capture.request().get()).isNull();
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void aStreamRejectsAMalformedHeaderValueWithoutSendingOrEchoingIt() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);
		Map<String, String> headers = Map.of("X-Gateway-Token", OpenRouterApiContractTests.GATEWAY_SECRET + "\n");

		assertThatThrownBy(() -> capture.api().chatCompletionStream(chatRequest(), headers))
			.isInstanceOf(IllegalArgumentException.class)
			.satisfies(thrown -> assertThat(OpenRouterApiContractTests.stackTrace(thrown))
				.doesNotContain(OpenRouterApiContractTests.GATEWAY_SECRET));
		assertThatThrownBy(() -> capture.api().responsesStream(responsesRequest(), headers))
			.isInstanceOf(IllegalArgumentException.class)
			.satisfies(thrown -> assertThat(OpenRouterApiContractTests.stackTrace(thrown))
				.doesNotContain(OpenRouterApiContractTests.GATEWAY_SECRET));
		assertThat(capture.request().get()).isNull();
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void aStreamErrorRedactsTheHeaderValuesThatAGatewayEchoes() {
		Capture capture = capturingApi(HttpStatus.UNAUTHORIZED, MediaType.APPLICATION_JSON_VALUE,
				OpenRouterApiContractTests.GATEWAY_ECHO_BODY);
		Map<String, String> headers = Map.of("X-Gateway-Token", OpenRouterApiContractTests.GATEWAY_SECRET);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest(), headers))
			.expectErrorSatisfies(OpenRouterApiContractTests::assertGatewaySecretRedacted)
			.verify();
		StepVerifier.create(capture.api().responsesStream(responsesRequest(), headers))
			.expectErrorSatisfies(OpenRouterApiContractTests::assertGatewaySecretRedacted)
			.verify();
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void chatCompletionStreamSendsAuthorizationAndStreamTrueOnTheWire() {
		// The streaming WebClient is a separate code path from the blocking RestClient
		// interceptor: a regression stripping the Bearer token (or the stream flag) from
		// this path would be invisible to the blocking contract tests.
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);

		capture.api().chatCompletionStream(chatRequest()).blockLast(Duration.ofSeconds(5));

		ClientRequest request = capture.request().get();
		assertThat(request.headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer test-key");
		assertThat(serializedBody(request)).contains("\"stream\":true");
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void responsesStreamSendsAuthorizationAndStreamTrueOnTheWire() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, RESPONSES_COMPLETED_SSE);

		capture.api().responsesStream(responsesRequest()).blockLast(Duration.ofSeconds(5));

		ClientRequest request = capture.request().get();
		assertThat(request.headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer test-key");
		assertThat(serializedBody(request)).contains("\"stream\":true");
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void streamingRequestsCarryConfiguredAttributionHeaders() {
		// Attribution on the streaming path goes through WebClient defaultHeaders, a
		// different mechanism from the blocking RestClient interceptor covered in
		// OpenRouterApiContractTests -- it needs its own wire assertion.
		AtomicReference<ClientRequest> captured = new AtomicReference<>();
		ExchangeFunction exchange = request -> {
			captured.set(request);
			return Mono.just(ClientResponse.create(HttpStatus.OK)
				.header("Content-Type", MediaType.TEXT_EVENT_STREAM_VALUE)
				.body(DONE_ONLY_SSE)
				.build());
		};
		OpenRouterApi api = OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl("https://openrouter.test/api/v1")
			.httpReferer("https://app.example")
			.appTitle("My App")
			.appCategories("translation,programming")
			.webClientBuilder(WebClient.builder().exchangeFunction(exchange))
			.build();

		api.chatCompletionStream(chatRequest()).blockLast(Duration.ofSeconds(5));

		HttpHeaders headers = captured.get().headers();
		assertThat(headers.getFirst("HTTP-Referer")).isEqualTo("https://app.example");
		assertThat(headers.getFirst("X-OpenRouter-Title")).isEqualTo("My App");
		assertThat(headers.getFirst("X-OpenRouter-Categories")).isEqualTo("translation,programming");
	}

	@Tag("http")
	@Tag("http.client")
	@Test
	void streamingRequestsOmitAttributionHeadersWhenNotConfigured() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, DONE_ONLY_SSE);

		capture.api().chatCompletionStream(chatRequest()).blockLast(Duration.ofSeconds(5));

		HttpHeaders headers = capture.request().get().headers();
		assertThat(headers.headerNames()).doesNotContain("HTTP-Referer", "X-OpenRouter-Title",
				"X-OpenRouter-Categories");
	}

	private String serializedBody(ClientRequest request) {
		MockClientHttpRequest mockRequest = new MockClientHttpRequest(HttpMethod.POST, request.url());
		request.writeTo(mockRequest, ExchangeStrategies.withDefaults()).block(Duration.ofSeconds(5));
		return mockRequest.getBodyAsString().block(Duration.ofSeconds(5));
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void passesMidStreamErrorChunkThroughWithoutFailingTheFlux() {
		// A normal token event, then a top-level error chunk over the same HTTP 200
		// stream. The API layer does NOT fail the flux: it emits the parsed error chunk
		// and completes normally, leaving it to the mapper layer to raise the error.
		String sse = """
				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"Hel"}}]}

				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","error":{"code":"server_error","message":"provider dropped"}}

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("Hel"))
			// The error chunk parses into a ChatCompletionChunk with a populated error
			// object; the mapper (not the API parser) raises it. The API layer hands the
			// raw chunk through, so callers can inspect the error field.
			.assertNext(chunk -> {
				assertThat(chunk.error()).isNotNull();
				String message = chunk.error().message();
				assertThat(message).isEqualTo("provider dropped");
			})
			.verifyComplete();
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void streamFailsWithApiExceptionPreservingStatusAndBodyOnErrorStatus() {
		Capture capture = capturingApi(HttpStatus.PAYMENT_REQUIRED, MediaType.APPLICATION_JSON_VALUE,
				"{\"error\":{\"message\":\"insufficient credits\"}}");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest())).expectErrorSatisfies(error -> {
			assertThat(error).isInstanceOf(OpenRouterNonTransientApiException.class);
			OpenRouterHttpFailure ex = (OpenRouterHttpFailure) error;
			assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
			assertThat(ex.getResponseBody()).contains("insufficient credits");
			assertThat(ex.getCategory()).isEqualTo(OpenRouterErrorCategory.BILLING_CREDITS);
		}).verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void theDebugEventBeforeTheReplyIsKeptInBothModes() {
		String debug = "\"debug\":{\"echo_upstream_body\":{\"model\":\"synthetic\"}}";
		Capture chat = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, "data: {\"choices\":[]," + debug
				+ "}\n\ndata: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"},\"finish_reason\":\"stop\"}]}\n\n"
				+ "data: [DONE]\n\n");
		Capture responses = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"type\":\"response.debug\"," + debug
						+ "}\n\ndata: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp-1\"}}\n\n");

		StepVerifier
			.create(OpenRouterChatModel.builder()
				.openRouterApi(chat.api())
				.options(OpenRouterChatOptions.builder().model("synthetic").build())
				.build()
				.stream(new Prompt("hi")))
			.assertNext(response -> assertThat(response.getResults()).isEmpty())
			.assertNext(response -> assertThat(response.getResult().getOutput().getText()).isEqualTo("Hi"))
			.verifyComplete();
		StepVerifier.create(responses.api().responsesStream(ResponsesRequest.builder().input("hi").build()))
			.assertNext(event -> assertThat(event.debug().at("/echo_upstream_body/model").stringValue())
				.isEqualTo("synthetic"))
			.assertNext(event -> assertThat(event.type()).isEqualTo("response.completed"))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"choices\":null}", "{\"choices\":[]}",
			"{\"choices\":[null],\"usage\":{\"total_tokens\":1}}" })
	void rejectsMissingChoicesAndNullChoiceEntries(String json) {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: " + json + "\n\ndata: [DONE]\n\n");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
				.hasMessage("OpenRouter chat chunk requires non-null choices or usage"))
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = { "[", "[bad]", "42 trailing", "true false", "\"unterminated", "{} {}" })
	void keepsJacksonCauseForMalformedChunks(String json) {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: " + json + "\n\ndata: [DONE]\n\n");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
				.hasMessage("Failed to decode OpenRouter stream chunk")
				.hasCauseInstanceOf(JacksonException.class))
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = {
			"{\"probe\":1,\"choices\":\"bad\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}],\"probe\":\"OK\"}",
			"{\"probe\":1,\"probe\":\"OK\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}]}" })
	void duplicateKeysKeepTheLastValue(String json) {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: " + json + "\n\ndata: [DONE]\n\n");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest())).assertNext(chunk -> {
			assertThat(chunk.choices().get(0).delta().content()).isEqualTo("OK");
			assertThat(chunk.extensions()).containsEntry("probe", "OK");
		}).verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@CsvSource({ "1.50,1.5", "-0,0", "1e400,Infinity", "502,502" })
	void numbersInStringFieldsKeepTheTreeBindingText(String literal, String expected) {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, "data: {\"id\":" + literal
				+ ",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.id()).isEqualTo(expected))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void bigDecimalMappersKeepTheTreeRangeCheck() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"choices\":[],\"usage\":{\"cost\":1e400}}\n\ndata: [DONE]\n\n",
				JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build());

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
				.hasMessage("Failed to decode OpenRouter stream chunk"))
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void treeNullPropertySettingAppliesToExtensions() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"probe\":null,\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n",
				JsonMapper.builder().disable(JsonNodeFeature.READ_NULL_PROPERTIES).build());

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.extensions()).doesNotContainKey("probe"))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void providerErrorTakesPrecedenceOverNullChoiceValidation() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"choices\":[null],\"error\":{\"message\":\"synthetic error\"}}\n\n");

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.error().message()).isEqualTo("synthetic error"))
			.verifyComplete();
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void responsesStreamFailsWithApiExceptionOnErrorStatus() {
		Capture capture = capturingApi(HttpStatus.SERVICE_UNAVAILABLE, MediaType.APPLICATION_JSON_VALUE,
				"{\"error\":{\"message\":\"overloaded\"}}");

		StepVerifier.create(capture.api().responsesStream(responsesRequest())).expectErrorSatisfies(error -> {
			assertThat(error).isInstanceOf(OpenRouterTransientApiException.class);
			OpenRouterHttpFailure ex = (OpenRouterHttpFailure) error;
			assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
			assertThat(ex.getResponseBody()).contains("overloaded");
		}).verify();
	}

	@Tag("http")
	@Tag("http.errors")
	@Test
	void imageStreamUsesSameTransientClassificationOnErrorStatus() {
		Capture capture = capturingApi(HttpStatus.BAD_GATEWAY, MediaType.APPLICATION_JSON_VALUE,
				"{\"error\":{\"message\":\"provider unavailable\"}}");

		StepVerifier.create(capture.api().imagesStream(imagesRequest())).expectErrorSatisfies(error -> {
			assertThat(error).isInstanceOf(OpenRouterTransientApiException.class);
			OpenRouterHttpFailure exception = (OpenRouterHttpFailure) error;
			assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
			assertThat(exception.getEndpoint()).isEqualTo("/images");
		}).verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void emitsFinalUsageChunkWhenUsageRequested() {
		String sse = """
				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"Hi"},"finish_reason":"stop"}]}

				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[],"usage":{"prompt_tokens":5,"completion_tokens":2,"total_tokens":7}}

				data: [DONE]

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("Hi"))
			.assertNext(chunk -> {
				assertThat(chunk.choices()).isEmpty();
				assertThat(chunk.usage().totalTokens()).isEqualTo(7);
			})
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void parsesSingleLineDataEventFollowedByDoneMarker() {
		// A complete chat-completion chunk delivered on one SSE "data:" line, then the
		// terminal "data: [DONE]" marker which the parser drops. Confirms a full single
		// event parses end to end.
		String sse = """
				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"Multi"}}]}

				data: [DONE]

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("Multi"))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@CsvSource({ "chat,1", "chat,7", "chat,4096", "responses,1", "responses,7", "responses,4096", "images,1",
			"images,7", "images,4096" })
	void parsesMultilineDataAcrossBufferBoundaries(String endpoint, int bufferSize) {
		String text = "caf\u00e9 \uD83D\uDE00 \u2028 data: [DONE]";
		String json = switch (endpoint) {
			case "chat" -> "{\n\"choices\": [\n{\"index\":0,\"delta\":{\"content\":\"" + text + "\"}}\n]\n}";
			case "responses" -> "{\n\"type\":\"response.output_text.delta\",\n\"delta\":\"" + text + "\"\n}";
			case "images" -> "{\n\"type\":\"image_generation.partial_image\",\n\"b64_json\":\"" + text + "\"\n}";
			default -> throw new IllegalArgumentException(endpoint);
		};
		for (String newline : List.of("\n", "\r\n")) {
			String sse = ": keepalive\n\ndata:\n\ndata:   \n\ndata: " + json.replace("\n", "\n: comment\ndata: ")
					+ "\n\n" + (endpoint.equals("responses") ? RESPONSES_COMPLETED_SSE : "")
					+ "data: [DONE]\n\ndata: {invalid}\n\n";
			byte[] bytes = sse.replace("\n", newline).getBytes(StandardCharsets.UTF_8);
			Flux<DataBuffer> body = Flux.range(0, (bytes.length + bufferSize - 1) / bufferSize)
				.map(i -> new DefaultDataBufferFactory().wrap(java.util.Arrays.copyOfRange(bytes, i * bufferSize,
						Math.min(bytes.length, (i + 1) * bufferSize))));
			OpenRouterApi api = OpenRouterApi.builder()
				.apiKey("test-key")
				.webClientBuilder(WebClient.builder()
					.exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.OK)
						.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
						.body(body)
						.build())))
				.build();
			Flux<String> values = switch (endpoint) {
				case "chat" ->
					api.chatCompletionStream(chatRequest()).map(chunk -> chunk.choices().get(0).delta().content());
				case "responses" -> api.responsesStream(responsesRequest())
					.filter(event -> event.delta() != null)
					.map(event -> event.delta());
				case "images" -> api.imagesStream(imagesRequest()).map(event -> event.b64Json());
				default -> throw new IllegalArgumentException(endpoint);
			};
			StepVerifier.create(values).expectNext(text).expectComplete().verify(Duration.ofSeconds(5));
		}
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void splitsCoalescedJsonDocumentsInOneSsePayloadIntoSeparateChunks() {
		// Some proxies and providers coalesce several complete JSON events into a
		// single SSE data payload (multiple "data:" lines in one event). The parser's
		// newline re-split turns each line back into its own chunk instead of failing
		// on the concatenated payload. This pins the deliberate defensive behavior in
		// EventStreamDecoder#decode.
		String sse = """
				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"first"}}]}
				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"second"}}]}

				data: [DONE]

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("first"))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("second"))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void ignoresKeepAliveCommentLines() {
		String sse = """
				: OPENROUTER PROCESSING

				data: {"id":"gen-1","object":"chat.completion.chunk","model":"openai/gpt-5.4-mini","choices":[{"index":0,"delta":{"content":"Hi"}}]}

				data: [DONE]

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("Hi"))
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = { "data: {not valid json}\n\n", "data: {\ndata: \"choices\": [\ndata: }\n\n" })
	void malformedJsonStreamLineFailsWithProtocolErrorNotApiException(String sse) {
		// A line that looks like a data line but is invalid JSON is a protocol failure,
		// not a provider error -- callers must be able to tell them apart.
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().chatCompletionStream(chatRequest()))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
				.isNotInstanceOf(OpenRouterInBandErrorException.class))
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = { "synthetic-invalid", "{invalid}", "[]", "[{}]", "null", "42", "true", "\"text\"",
			"{} trailing" })
	void invalidPayloadFailsAtCorruptionAndCancelsUpstream(String invalid) {
		for (String endpoint : List.of("chat", "responses", "images", "chat-model", "responses-model")) {
			for (int position = 0; position < 3; position++) {
				for (String separator : List.of("\n\n", "\n")) {
					String valid = endpoint.startsWith("chat")
							? "{\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}]}"
							: endpoint.startsWith("responses")
									? "{\"type\":\"response.output_text.delta\",\"delta\":\"OK\"}"
									: "{\"type\":\"image_generation.completed\",\"b64_json\":\"aW1hZ2U=\"}";
					String terminal = endpoint.startsWith("responses") ? RESPONSES_COMPLETED_SSE : DONE_ONLY_SSE;
					String sse = ("data: " + valid + separator).repeat(position) + "data: " + invalid + separator
							+ ("data: " + valid + separator).repeat(2 - position) + terminal;
					AtomicBoolean cancelled = new AtomicBoolean();
					AtomicBoolean subscribed = new AtomicBoolean();
					Flux<DataBuffer> body = Flux
						.<DataBuffer>just(new DefaultDataBufferFactory().wrap(sse.getBytes(StandardCharsets.UTF_8)))
						.concatWith(Flux.never())
						.doOnCancel(() -> cancelled.set(true));
					OpenRouterApi api = OpenRouterApi.builder()
						.apiKey("test-key")
						.webClientBuilder(WebClient.builder()
							.exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.OK)
								.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
								.body(Flux.defer(() -> subscribed.compareAndSet(false, true) ? body : Flux.empty()))
								.build())))
						.build();
					Flux<?> stream = switch (endpoint) {
						case "chat" -> api.chatCompletionStream(chatRequest());
						case "responses" -> api.responsesStream(responsesRequest());
						case "images" -> api.imagesStream(imagesRequest());
						default -> OpenRouterChatModel.builder()
							.openRouterApi(api)
							.build()
							.stream(new Prompt("hello", OpenRouterChatOptions.builder()
								.model("synthetic-model")
								.requestMode(endpoint.equals("chat-model") ? OpenRouterRequestMode.CHAT_COMPLETIONS
										: OpenRouterRequestMode.RESPONSES)
								.build()));
					};
					// A coalesced payload starting with invalid JSON fails as a whole.
					StepVerifier.create(stream).expectNextCount(position).expectErrorSatisfies(error -> {
						assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
							.isNotInstanceOf(OpenRouterTruncatedResponseException.class);
					}).verify(Duration.ofSeconds(3));
					assertThat(cancelled).as("%s, position %s", endpoint, position).isTrue();
				}
			}
		}
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@ParameterizedTest
	@ValueSource(strings = { "response.completed", "response.incomplete", "response.failed" })
	void malformedResponsesTerminalPayloadFailsDecoding(String type) {
		String sse = "data: {\"type\":\"" + type
				+ "\",\"response\":{\"status\":\"incomplete\",\"usage\":\"malformed\"}}\n\n";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().responsesStream(responsesRequest()))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(OpenRouterProtocolException.class)
				.hasMessage("Failed to decode OpenRouter stream chunk"))
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.sse")
	@Test
	void responsesStreamParsesEventsAsTypedStreamEvents() {
		String sse = """
				data: {"type":"response.output_text.delta","delta":"hello"}

				data: [DONE]

				""";
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE, sse);

		StepVerifier.create(capture.api().responsesStream(responsesRequest())).assertNext(event -> {
			assertThat(event.type()).isEqualTo("response.output_text.delta");
			assertThat(event.delta()).isEqualTo("hello");
		}).expectError(OpenRouterTruncatedResponseException.class).verify();
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@ParameterizedTest
	@CsvSource({ "chat,false", "chat,true", "images,false", "images,true" })
	void doneCompletesAndCancelsOpenBody(String endpoint, boolean timeout) {
		assertTerminalBody(endpoint, timeout, "data: {\"choices\":[{\"index\":0,\"delta\":{}}]}\n\ndata: [DONE]\n\n",
				1);
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@ParameterizedTest
	@ValueSource(strings = { "chat", "images" })
	void coalescedDoneStopsBeforeTrailingMalformedData(String endpoint) {
		assertTerminalBody(endpoint, false,
				"data: {\"choices\":[{\"index\":0,\"delta\":{}}]}\ndata: data: [DONE]\ndata: {invalid}\n\n", 1);
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@ParameterizedTest
	@CsvSource({ "responses,response.completed", "responses,response.failed", "responses,response.incomplete",
			"responses,error", "responses,response.failed.error", "responses,response.output_text.error",
			"images,error" })
	void typedTerminalEventIsEmittedBeforeCancellation(String endpoint, String type) {
		assertTerminalBody(endpoint, false, "data: {\"type\":\"" + type + "\"}\n\ndata: {invalid}\n\n", 1);
	}

	@Tag("multimodal")
	@Tag("multimodal.image-model")
	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void imageStreamPreservesMultipleImagesAndFinalUsage(boolean sse) {
		String body = sse
				? """
						data: {"type":"image_generation.completed","b64_json":"aW1hZ2Ux"}

						data: {"type":"image_generation.completed","b64_json":"aW1hZ2Uy","usage":{"total_tokens":42,"cost":0.03}}

						data: [DONE]

						"""
				: """
						{"data":[{"b64_json":"aW1hZ2Ux"},{"b64_json":"aW1hZ2Uy"}],"usage":{"total_tokens":42,"cost":0.03}}
						""";
		Capture capture = capturingApi(HttpStatus.OK,
				sse ? MediaType.TEXT_EVENT_STREAM_VALUE : MediaType.APPLICATION_JSON_VALUE, body);
		// n is an upper bound; returning fewer images must still complete at [DONE].
		ImagesRequest request = new ImagesRequest("test-image", "synthetic images", 3, null, null, null, null, null,
				null, null, null, true, null, null);
		StepVerifier.create(capture.api().imagesStream(request))
			.assertNext(event -> assertThat(event.b64Json()).isEqualTo("aW1hZ2Ux"))
			.assertNext(event -> {
				assertThat(event.b64Json()).isEqualTo("aW1hZ2Uy");
				assertThat(event.usage().totalTokens()).isEqualTo(42);
				assertThat(event.usage().cost()).isEqualTo(0.03);
			})
			.verifyComplete();
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void completedImageWithoutDoneIsTruncated() {
		Capture capture = capturingApi(HttpStatus.OK, MediaType.TEXT_EVENT_STREAM_VALUE,
				"data: {\"type\":\"image_generation.completed\",\"b64_json\":\"aW1hZ2U=\"}\n\n");
		StepVerifier.create(capture.api().imagesStream(imagesRequest()))
			.expectNextCount(1)
			.expectError(OpenRouterTruncatedResponseException.class)
			.verify();
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void imageCompletionDoesNotHideLaterErrorsAndDoneCancelsOpenBody() {
		String completed = "data: {\"type\":\"image_generation.completed\",\"b64_json\":\"aW1hZ2U=\"}\n\n";
		assertTerminalBody("images", false, completed + DONE_ONLY_SSE + "data: {invalid}\n\n", 1);
		assertTerminalBody("images", false,
				completed
						+ "data: {\"type\":\"error\",\"error\":{\"message\":\"failed\",\"code\":\"server_error\"}}\n\n",
				2);
	}

	private void assertTerminalBody(String endpoint, boolean timeout, String sse, long count) {
		AtomicBoolean cancelled = new AtomicBoolean();
		// Model an HTTP body that stays open after the protocol has finished.
		Flux<DataBuffer> body = Flux
			.<DataBuffer>just(new DefaultDataBufferFactory().wrap(sse.getBytes(StandardCharsets.UTF_8)))
			.concatWith(Flux.never())
			.doOnCancel(() -> cancelled.set(true));
		// A real response body is single-use; releaseBody must not replay the fixture.
		AtomicBoolean subscribed = new AtomicBoolean();
		ExchangeFunction exchange = request -> Mono.just(ClientResponse.create(HttpStatus.OK)
			.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
			.body(Flux.defer(() -> subscribed.compareAndSet(false, true) ? body : Flux.empty()))
			.build());
		OpenRouterApi api = OpenRouterApi.builder()
			.apiKey("test-key")
			.webClientBuilder(WebClient.builder().exchangeFunction(exchange))
			.timeout(timeout ? Duration.ofSeconds(1) : null)
			.build();
		Flux<?> stream = switch (endpoint) {
			case "chat" -> api.chatCompletionStream(chatRequest());
			case "responses" -> api.responsesStream(responsesRequest());
			case "images" -> api.imagesStream(imagesRequest());
			default -> throw new IllegalArgumentException(endpoint);
		};
		StepVerifier.create(stream).expectNextCount(count).expectComplete().verify(Duration.ofSeconds(3));
		assertThat(cancelled).isTrue();
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@ParameterizedTest
	@ValueSource(strings = { "responses", "images" })
	void prematureEofFailsWithoutReplayAndTerminalStateIsPerSubscription(String endpoint) {
		String partial = endpoint.equals("responses")
				? "data: {\"type\":\"response.output_text.delta\",\"delta\":\"hello\"}\n\n"
				: "data: {\"type\":\"image_generation.partial_image\",\"b64_json\":\"aW1hZ2U=\"}\n\n";
		AtomicInteger requests = new AtomicInteger();
		String terminal = endpoint.equals("responses") ? RESPONSES_COMPLETED_SSE : DONE_ONLY_SSE;
		AtomicReference<String> body = new AtomicReference<>(partial + terminal);
		OpenRouterApi api = OpenRouterApi.builder()
			.apiKey("test-key")
			.webClientBuilder(WebClient.builder().exchangeFunction(request -> {
				requests.incrementAndGet();
				return Mono.just(ClientResponse.create(HttpStatus.OK)
					.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
					.body(body.get())
					.build());
			}))
			.build();
		Flux<?> stream = endpoint.equals("responses") ? api.responsesStream(responsesRequest())
				: api.imagesStream(imagesRequest());
		StepVerifier.create(stream).expectNextCount(endpoint.equals("responses") ? 2 : 1).verifyComplete();
		body.set(partial);
		StepVerifier.create(stream).expectNextCount(1).expectError(OpenRouterTruncatedResponseException.class).verify();
		// Cancellation after a preview is intentional, even without protocol termination.
		StepVerifier.create(stream.take(1)).expectNextCount(1).verifyComplete();
		body.set(": keepalive\n\n");
		StepVerifier.create(stream).expectError(OpenRouterTruncatedResponseException.class).verify();
		body.set("");
		StepVerifier.create(stream).expectError(OpenRouterTruncatedResponseException.class).verify();
		body.set(partial + terminal);
		StepVerifier.create(stream).expectNextCount(endpoint.equals("responses") ? 2 : 1).verifyComplete();
		assertThat(requests).hasValue(6);
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void upstreamErrorAfterProtocolTerminationDoesNotFailCompletedStream() {
		Flux<DataBuffer> chatBody = Flux
			.<DataBuffer>just(new DefaultDataBufferFactory()
				.wrap(("data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"OK\"}}]}\n\n" + DONE_ONLY_SSE)
					.getBytes(StandardCharsets.UTF_8)))
			.concatWith(Flux.error(new java.io.IOException("connection reset after [DONE]")));
		OpenRouterApi chatApi = OpenRouterApi.builder()
			.apiKey("test-key")
			.webClientBuilder(WebClient.builder()
				.exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.OK)
					.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
					.body(chatBody)
					.build())))
			.build();
		StepVerifier.create(chatApi.chatCompletionStream(chatRequest()))
			.assertNext(chunk -> assertThat(chunk.choices().get(0).delta().content()).isEqualTo("OK"))
			.expectComplete()
			.verify(Duration.ofSeconds(3));

		Flux<DataBuffer> responsesBody = Flux
			.<DataBuffer>just(new DefaultDataBufferFactory()
				.wrap((RESPONSES_COMPLETED_SSE + DONE_ONLY_SSE).getBytes(StandardCharsets.UTF_8)))
			.concatWith(Flux.error(new java.io.IOException("connection reset after completion")));
		OpenRouterApi responsesApi = OpenRouterApi.builder()
			.apiKey("test-key")
			.webClientBuilder(WebClient.builder()
				.exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.OK)
					.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
					.body(responsesBody)
					.build())))
			.build();
		StepVerifier.create(responsesApi.responsesStream(responsesRequest()))
			.assertNext(event -> assertThat(event.type()).isEqualTo("response.completed"))
			.expectComplete()
			.verify(Duration.ofSeconds(3));
	}

	@Tag("streaming")
	@Tag("streaming.lifecycle")
	@Test
	void responsesTrailingDoneThenInvalidStopsWithoutDecodingInvalid() {
		assertTerminalBody("responses", false, RESPONSES_COMPLETED_SSE + DONE_ONLY_SSE + "data: {invalid}\n\n", 1);
	}

	private record Capture(OpenRouterApi api, AtomicReference<ClientRequest> request) {
	}

}
