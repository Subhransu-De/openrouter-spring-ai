package de.subhransu.openrouter.springai.errors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import de.subhransu.openrouter.springai.api.OpenRouterApi;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.audio.OpenRouterAudioSpeechModel;
import de.subhransu.openrouter.springai.audio.OpenRouterAudioSpeechOptions;
import de.subhransu.openrouter.springai.audio.OpenRouterAudioTranscriptionModel;
import de.subhransu.openrouter.springai.audio.OpenRouterAudioTranscriptionOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterChatModel;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import de.subhransu.openrouter.springai.decision.OpenRouterDecisionModel;
import de.subhransu.openrouter.springai.decision.OpenRouterDecisionOptions;
import de.subhransu.openrouter.springai.embedding.OpenRouterEmbeddingModel;
import de.subhransu.openrouter.springai.embedding.OpenRouterEmbeddingOptions;
import de.subhransu.openrouter.springai.image.OpenRouterImageModel;
import de.subhransu.openrouter.springai.image.OpenRouterImageOptions;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.decision.DecisionPrompt;
import org.springframework.ai.decision.input.DecisionInput;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.image.ImagePrompt;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Verifies that an API key echoed back by an upstream error body or header never reaches
 * any exception message, cause, suppressed throwable, or diagnostic field across every
 * model endpoint.
 */
@Tag("http")
@Tag("http.errors")
class OpenRouterSecretLeakTests {

	private static final String CANARY_KEY = "synthetic-canary-token-00000000";

	private static final String ECHO_BODY = "{\"error\":{\"code\":\"upstream\",\"message\":\"bad header Bearer "
			+ CANARY_KEY + " and raw " + CANARY_KEY + "\"}}";

	private static final RetryTemplate NO_RETRIES = new RetryTemplate(
			RetryPolicy.builder().backOff(new FixedBackOff(0, 0)).build());

	@ParameterizedTest
	@ValueSource(ints = { 400, 401, 402, 403, 408, 429, 500, 502, 503 })
	void blockingAndStreamingModelFailuresNeverLeakTheApiKey(int status) {
		HttpStatus httpStatus = HttpStatus.valueOf(status);

		// Chat Completions call + stream
		assertNoKeyLeak(httpStatus,
				api -> chatModel(api, OpenRouterRequestMode.CHAT_COMPLETIONS).call(new Prompt("hi")));
		assertNoKeyLeak(httpStatus,
				api -> chatModel(api, OpenRouterRequestMode.CHAT_COMPLETIONS).stream(new Prompt("hi"))
					.collectList()
					.block());

		// Responses call + stream
		assertNoKeyLeak(httpStatus, api -> chatModel(api, OpenRouterRequestMode.RESPONSES).call(new Prompt("hi")));
		assertNoKeyLeak(httpStatus,
				api -> chatModel(api, OpenRouterRequestMode.RESPONSES).stream(new Prompt("hi")).collectList().block());

		// Embeddings
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterEmbeddingModel.builder()
					.openRouterApi(api)
					.options(OpenRouterEmbeddingOptions.builder().model("openai/text-embedding-3-small").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.call(new EmbeddingRequest(List.of("hi"), null)));

		// Images call + stream
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterImageModel.builder()
					.openRouterApi(api)
					.options(OpenRouterImageOptions.builder().model("openai/gpt-image-1").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.call(new ImagePrompt("cat")));
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterImageModel.builder()
					.openRouterApi(api)
					.options(OpenRouterImageOptions.builder().model("openai/gpt-image-1").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.stream(new ImagePrompt("cat"))
					.collectList()
					.block());

		// Decisions
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterDecisionModel.builder()
					.openRouterApi(api)
					.options(OpenRouterDecisionOptions.builder().model("openrouter/decision").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.call(DecisionPrompt.builder()
						.input(DecisionInput.text("ok"))
						.question("valid", YesNoQuestion.of("valid?"))
						.build()));

		// Audio speech call + stream
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterAudioSpeechModel.builder()
					.openRouterApi(api)
					.options(OpenRouterAudioSpeechOptions.builder().model("openai/tts-1").voice("alloy").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.call(new TextToSpeechPrompt("hello")));
		assertNoKeyLeak(httpStatus,
				api -> OpenRouterAudioSpeechModel.builder()
					.openRouterApi(api)
					.options(OpenRouterAudioSpeechOptions.builder().model("openai/tts-1").voice("alloy").build())
					.retryTemplate(NO_RETRIES)
					.build()
					.stream(new TextToSpeechPrompt("hello"))
					.collectList()
					.block());

		// Audio transcription
		assertNoKeyLeak(httpStatus, api -> OpenRouterAudioTranscriptionModel.builder()
			.openRouterApi(api)
			.options(OpenRouterAudioTranscriptionOptions.builder().model("openai/whisper-1").audioFormat("wav").build())
			.retryTemplate(NO_RETRIES)
			.build()
			.call(new AudioTranscriptionPrompt(new ByteArrayResource(new byte[] { 1, 2, 3 }))));
	}

	private static OpenRouterChatModel chatModel(OpenRouterApi api, OpenRouterRequestMode mode) {
		return OpenRouterChatModel.builder()
			.openRouterApi(api)
			.options(OpenRouterChatOptions.builder().model("openai/gpt-5.4").requestMode(mode).build())
			.retryTemplate(NO_RETRIES)
			.build();
	}

	private static void assertNoKeyLeak(HttpStatus status, Consumer<OpenRouterApi> call) {
		AtomicInteger hits = new AtomicInteger();
		RestClient.Builder restBuilder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(restBuilder).build();
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.APPLICATION_JSON);
		headers.add("X-Echo-Auth", "Bearer " + CANARY_KEY);
		server.expect(anything()).andRespond(request -> {
			hits.incrementAndGet();
			return withStatus(status).headers(headers).body(ECHO_BODY).createResponse(request);
		});

		WebClient.Builder webBuilder = WebClient.builder().exchangeFunction(request -> {
			hits.incrementAndGet();
			return Mono.just(ClientResponse.create(status)
				.header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
				.header("X-Echo-Auth", "Bearer " + CANARY_KEY)
				.body(ECHO_BODY)
				.build());
		});

		OpenRouterApi api = OpenRouterApi.builder()
			.apiKey(CANARY_KEY)
			.baseUrl("https://openrouter.example.test/api/v1")
			.restClientBuilder(restBuilder)
			.webClientBuilder(webBuilder)
			.build();

		Throwable thrown = catchThrowable(() -> call.accept(api));
		assertThat(hits.get()).as("mock echoing HTTP %d response must be consumed", status.value()).isEqualTo(1);
		assertThat(thrown).isInstanceOf(OpenRouterHttpFailure.class);
		assertThat(((OpenRouterHttpFailure) thrown).getStatusCode()).isEqualTo(status);
		assertThat(allDiagnosticStrings(thrown)).noneMatch(text -> text.contains(CANARY_KEY));
	}

	private static Stream<String> allDiagnosticStrings(Throwable error) {
		Stream<String> own = Stream.of(String.valueOf(error.getMessage()), error.toString());
		if (error instanceof OpenRouterHttpFailure failure) {
			own = Stream.concat(own,
					Stream.of(String.valueOf(failure.getResponseBody()),
							String.valueOf(failure.getErrorDetails().message()),
							String.valueOf(failure.getErrorDetails().metadata())));
		}
		Stream<String> nested = Stream.concat(Stream.ofNullable(error.getCause()), Arrays.stream(error.getSuppressed()))
			.flatMap(OpenRouterSecretLeakTests::allDiagnosticStrings);
		return Stream.concat(own, nested);
	}

}
