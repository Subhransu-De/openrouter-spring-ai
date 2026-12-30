package de.subhransu.openrouter.springai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.subhransu.openrouter.springai.api.dto.BatchRequest;
import de.subhransu.openrouter.springai.api.dto.BatchResponse;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ChatMessage;
import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.ImagesRequest;
import de.subhransu.openrouter.springai.api.dto.JobResponse;
import de.subhransu.openrouter.springai.api.dto.ModelEndpointsResponse;
import de.subhransu.openrouter.springai.api.dto.ModelsResponse;
import de.subhransu.openrouter.springai.api.dto.RerankRequest;
import de.subhransu.openrouter.springai.api.dto.RerankResponse;
import de.subhransu.openrouter.springai.api.dto.SpeechRequest;
import de.subhransu.openrouter.springai.api.dto.VideosRequest;
import de.subhransu.openrouter.springai.errors.OpenRouterHttpFailure;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.observation.tck.TestObservationRegistryAssert;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@Tag("api")
@Tag("api.request")
class OpenRouterApiEndpointsTests {

	private static final String BASE_URL = "https://openrouter.test/api/v1";

	private static final String MODEL = "synthetic/model:free";

	private static final String JOB = "gen-vid-1";

	private final RestClient.Builder restClientBuilder = RestClient.builder();

	private final MockRestServiceServer server = MockRestServiceServer.bindTo(this.restClientBuilder).build();

	private final OpenRouterApi api = OpenRouterApi.builder()
		.apiKey("test-key")
		.baseUrl(BASE_URL)
		.restClientBuilder(this.restClientBuilder)
		.build();

	static Stream<Arguments> requestsWithoutABody() {
		String get = "GET";
		return Stream.of(
				arguments(get, "/models?q=a%20b%26c", api -> api.models(Map.of("q", "a b&c")).totalCount(),
						"{\"data\":[],\"total_count\":3}", 3),
				arguments(get, "/models/user", api -> api.userModels(Map.of()).data(), "{\"data\":[]}", List.of()),
				arguments(get, "/audio/speech/models",
						api -> api.endpointModels("/audio/speech").data().get(0).extensions(),
						"{\"data\":[{\"id\":\"a/b\",\"supported_parameters\":{\"voice\":true}}]}",
						Map.of("supported_parameters", Map.of("voice", true))),
				arguments(get, "/model/synthetic/model%3Afree", api -> api.model(MODEL).data().contextLength(),
						"{\"data\":{\"id\":\"synthetic/model\",\"context_length\":4096}}", 4096),
				arguments(get, "/generation?id=gen-1", api -> api.generation("gen-1").data().totalCost(),
						"{\"data\":{\"id\":\"gen-1\",\"total_cost\":0.0015,\"latency\":12}}", 0.0015),
				arguments(get, "/credits", api -> api.credits().data().totalUsage(),
						"{\"data\":{\"total_credits\":100.5,\"total_usage\":25.75}}", 25.75),
				arguments(get, "/key", api -> api.key().data().limitRemaining(),
						"{\"data\":{\"label\":\"sk\",\"limit\":100,\"limit_remaining\":74.5}}", 74.5),
				arguments(get, "/videos/gen-vid-1", api -> api.videoJob(JOB).extensions(),
						"{\"id\":\"gen-vid-1\",\"status\":\"in_progress\",\"progress\":40}", Map.of("progress", 40)),
				arguments(get, "/images/jobs/gen-img-1", api -> api.imageJob("gen-img-1").urls(),
						"{\"id\":\"gen-img-1\",\"status\":\"completed\",\"urls\":[\"https://example.test/a.png\"]}",
						List.of("https://example.test/a.png")),
				arguments(get, "/audio/speech/jobs/gen-tts-1", api -> api.speechJob("gen-tts-1").url(),
						"{\"id\":\"gen-tts-1\",\"status\":\"completed\",\"url\":\"https://example.test/a.mp3\"}",
						"https://example.test/a.mp3"),
				arguments(get, "/batches?status=completed", api -> api.batches(Map.of("status", "completed")).hasMore(),
						"{\"data\":[{\"id\":\"b-1\",\"results\":null}],\"has_more\":true,\"last_id\":\"b-1\"}", true),
				arguments(get, "/batches?status=validating&status=in_progress",
						api -> api.batches(Map.of("status", List.of("validating", "in_progress"))).extensions(),
						"{\"data\":[],\"first_id\":\"b-2\"}", Map.of("first_id", "b-2")),
				arguments(get, "/batches/b-1", api -> api.batch("b-1").requestCounts(),
						"{\"id\":\"b-1\",\"request_counts\":{\"total\":2,\"completed\":1,\"failed\":0}}",
						new BatchResponse.Counts(2, 1, 0)),
				arguments(get, "/batches/b-1/results", api -> api.batchResults("b-1", null).nextCursor(),
						"{\"data\":[],\"has_more\":true,\"next_cursor\":\"n/1\"}", "n/1"),
				arguments(get, "/batches/b-1/results?cursor=n%2F1",
						api -> api.batchResults("b-1", "n/1").data().get(0).customId(),
						"{\"data\":[{\"id\":\"r-1\",\"custom_id\":\"mine\",\"response\":{\"body\":{}},\"error\":null}]}",
						"mine"),
				arguments("POST", "/batches/b-1/cancel", api -> api.cancelBatch("b-1").status(),
						"{\"id\":\"b-1\",\"status\":\"cancelling\"}", "cancelling"),
				arguments("DELETE", "/batches/b-1", api -> api.deleteBatch("b-1").deletion(),
						"{\"id\":\"b-1\",\"deletion\":{\"openrouter\":\"deleted\"}}", Map.of("openrouter", "deleted")));
	}

	private static Arguments arguments(String method, String uri, Function<OpenRouterApi, Object> call, String response,
			Object expected) {
		return Arguments.of(method, uri, call, response, expected);
	}

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("requestsWithoutABody")
	void readsTheEndpoint(String method, String uri, Function<OpenRouterApi, Object> call, String response,
			Object expected) {
		this.server.expect(requestTo(BASE_URL + uri))
			.andExpect(method(HttpMethod.valueOf(method)))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
			.andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

		assertThat(call.apply(this.api)).isEqualTo(expected);
		this.server.verify();
	}

	@Test
	void modelAndProviderRecordsKeepEveryField() {
		this.server.expect(requestTo(BASE_URL + "/models")).andRespond(withSuccess("""
				{"data":[{"id":"a/b","name":"B","created":1692901234,"context_length":8192,
				  "architecture":{"tokenizer":"GPT"},"pricing":{"prompt":"0.00003"},
				  "supported_parameters":["tools"]}],"links":{"next":null},"total_count":1}
				""", MediaType.APPLICATION_JSON));
		this.server.expect(requestTo(BASE_URL + "/models/synthetic/model%3Afree/endpoints")).andRespond(withSuccess("""
				{"data":{"id":"a/b","name":"B","created":1692901234,"endpoints":[{"provider_name":"Synthetic",
				  "tag":"synthetic/fp8","context_length":8192,"pricing":{"prompt":"0.00003"},"quantization":"fp8",
				  "uptime_last_30m":99.5}]}}
				""", MediaType.APPLICATION_JSON));

		assertThat(this.api.models(Map.of()).data())
			.containsExactly(new ModelsResponse.Model("a/b", "B", null, 1692901234L, 8192, Map.of("tokenizer", "GPT"),
					Map.of("prompt", "0.00003"), Map.of("supported_parameters", List.of("tools"))));
		assertThat(this.api.modelEndpoints(MODEL).data().endpoints())
			.containsExactly(new ModelEndpointsResponse.Endpoint("Synthetic", "synthetic/fp8", 8192,
					Map.of("prompt", "0.00003"), "fp8", Map.of("uptime_last_30m", 99.5)));
	}

	@Test
	void rerankSendsTextAndImageDocuments() {
		this.server.expect(requestTo(BASE_URL + "/rerank")).andExpect(content().json("""
				{"model":"synthetic/rerank","query":"capital of France?","top_n":1,
				 "documents":["Paris",{"text":"Berlin","image":"https://example.test/b.png"}]}
				""", JsonCompareMode.STRICT)).andRespond(withSuccess("""
				{"id":"gen-rerank-1","model":"synthetic/rerank","provider":"Synthetic",
				 "results":[{"index":0,"relevance_score":0.98,"document":{"text":"Paris"}}],
				 "usage":{"search_units":1,"total_tokens":150,"cost":0.001}}
				""", MediaType.APPLICATION_JSON));

		RerankResponse response = this.api.rerank(new RerankRequest("synthetic/rerank", "capital of France?",
				List.of("Paris", new RerankRequest.Document("Berlin", "https://example.test/b.png")), 1));

		assertThat(response.results())
			.containsExactly(new RerankResponse.Result(0, 0.98, new RerankRequest.Document("Paris", null)));
		assertThat(response.usage()).isEqualTo(new RerankResponse.Usage(0.001, 1, 150));
	}

	@Test
	void jobsAreCreatedWithAnIdempotencyKey() {
		String accepted = "{\"id\":\"gen-1\",\"status\":\"pending\",\"polling_url\":\"https://example.test/gen-1\"}";
		Map<String, String> headers = Map.of("Idempotency-Key", "order-7");
		expectJob("/videos", """
				{"model":"synthetic/video","prompt":"a lighthouse","duration":5,
				 "input_references":[{"type":"image_url","image_url":{"url":"https://example.test/a.png"}}]}
				""", accepted);
		expectJob("/images/jobs", "{\"model\":\"synthetic/image\",\"prompt\":\"a lighthouse\"}", accepted);
		expectJob("/audio/speech/jobs", "{\"model\":\"synthetic/speech\",\"input\":\"Hello\"}", accepted);

		JobResponse video = this.api.createVideoJob(new VideosRequest("synthetic/video", "a lighthouse",
				Map.of("duration", 5, "input_references", List.of(ContentPart.image("https://example.test/a.png")))),
				headers);
		this.api.createImageJob(new ImagesRequest("synthetic/image", "a lighthouse", null, null, null, null, null, null,
				null, null, null, null, null, null), headers);
		this.api.createSpeechJob(SpeechRequest.builder().model("synthetic/speech").input("Hello").build(), headers);

		assertThat(video.id()).isEqualTo("gen-1");
		assertThat(video.status()).isEqualTo("pending");
		assertThat(video.pollingUrl()).isEqualTo("https://example.test/gen-1");
		this.server.verify();
	}

	@Test
	void videoParametersCannotReplaceTheModelOrPrompt() {
		for (String name : List.of("model", "prompt")) {
			Map<String, Object> parameters = Map.of(name, "other");
			assertThatThrownBy(() -> new VideosRequest("synthetic/video", "a lighthouse", parameters))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("must not set model or prompt");
		}
	}

	private void expectJob(String uri, String body, String response) {
		this.server.expect(requestTo(BASE_URL + uri))
			.andExpect(header("Idempotency-Key", "order-7"))
			.andExpect(content().json(body, JsonCompareMode.STRICT))
			.andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body(response));
	}

	@Test
	void aBatchSendsItsRequestsLast() {
		AtomicReference<String> body = new AtomicReference<>();
		this.server.expect(requestTo(BASE_URL + "/batches"))
			.andExpect(request -> body.set(((MockClientHttpRequest) request).getBodyAsString()))
			.andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
				.body("{\"id\":\"b-1\",\"status\":\"validating\",\"created_at\":1750000000}"));
		ChatCompletionRequest chat = ChatCompletionRequest.builder()
			.model(MODEL)
			.messages(List.of(new ChatMessage("user", "Hi", null, null, null)))
			.build();

		BatchResponse batch = this.api.createBatch(new BatchRequest("/v1/chat/completions", MODEL, null,
				"https://example.test/hook", List.of(new BatchRequest.Item("one", chat))));

		assertThat(batch.status()).isEqualTo("validating");
		assertThat(batch.extensions()).containsEntry("created_at", 1750000000);
		// OpenRouter reads the body as a stream and rejects a field after the requests.
		assertThat(body.get()).startsWith("{\"endpoint\":\"/v1/chat/completions\",\"model\":\"" + MODEL
				+ "\",\"callback_url\":\"https://example.test/hook\",\"requests\":[{\"custom_id\":\"one\",\"body\":{");
		assertThat(body.get()).endsWith("}}]}");
	}

	@Test
	void videoContentStreamsBytesAndRejectsJson() {
		AtomicReference<ClientRequest> sent = new AtomicReference<>();

		StepVerifier.create(streaming(sent, HttpStatus.OK, "video/mp4", "mp4").videoContent(JOB, 1))
			.assertNext(bytes -> assertThat(bytes).asString().isEqualTo("mp4"))
			.expectComplete()
			.verify(Duration.ofSeconds(5));
		assertThat(sent.get().url()).hasToString(BASE_URL + "/videos/gen-vid-1/content?index=1");
		StepVerifier.create(streaming(sent, HttpStatus.OK, "application/json", "{}").videoContent(JOB, 0))
			.expectError(OpenRouterProtocolException.class)
			.verify(Duration.ofSeconds(5));
		StepVerifier
			.create(streaming(sent, HttpStatus.CONFLICT, "application/json", "{\"error\":{\"code\":409}}")
				.videoContent(JOB, 0))
			.expectErrorSatisfies(
					error -> assertThat(((OpenRouterHttpFailure) error).getStatusCode()).isEqualTo(HttpStatus.CONFLICT))
			.verify(Duration.ofSeconds(5));
	}

	private static OpenRouterApi streaming(AtomicReference<ClientRequest> sent, HttpStatus status, String contentType,
			String body) {
		return OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl(BASE_URL)
			.webClientBuilder(WebClient.builder().exchangeFunction(request -> {
				sent.set(request);
				return Mono.just(
						ClientResponse.create(status).header(HttpHeaders.CONTENT_TYPE, contentType).body(body).build());
			}))
			.build();
	}

	@Test
	void observationsNameTheEndpointWithoutTheQuery() {
		TestObservationRegistry registry = TestObservationRegistry.create();
		RestClient.Builder observed = RestClient.builder().observationRegistry(registry);
		MockRestServiceServer.bindTo(observed)
			.build()
			.expect(requestTo(BASE_URL + "/models?q=a%2Bb"))
			.andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

		OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl(BASE_URL)
			.restClientBuilder(observed)
			.build()
			.models(Map.of("q", "a+b"));

		TestObservationRegistryAssert.assertThat(registry)
			.hasObservationWithNameEqualTo("http.client.requests")
			.that()
			.hasLowCardinalityKeyValue("uri", "/api/v1/models");
	}

	@Test
	void idsKeepTheVariablesOfATemplatedBaseUrl() {
		RestClient.Builder templated = RestClient.builder().defaultUriVariables(Map.of("host", "gateway.test"));
		MockRestServiceServer templatedServer = MockRestServiceServer.bindTo(templated).build();
		templatedServer.expect(requestTo("https://gateway.test/api/v1/model/synthetic/model%3Afree"))
			.andRespond(withSuccess("{\"data\":{\"id\":\"synthetic/model\"}}", MediaType.APPLICATION_JSON));
		templatedServer.expect(requestTo("https://gateway.test/api/v1/batches/b-1/results?cursor=n%2F1"))
			.andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
		AtomicReference<ClientRequest> sent = new AtomicReference<>();
		OpenRouterApi templatedApi = OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl("https://{host}/api/v1")
			.restClientBuilder(templated)
			.webClientBuilder(WebClient.builder()
				.defaultUriVariables(Map.of("host", "gateway.test"))
				.exchangeFunction(request -> {
					sent.set(request);
					return Mono.just(ClientResponse.create(HttpStatus.OK)
						.header(HttpHeaders.CONTENT_TYPE, "video/mp4")
						.body("mp4")
						.build());
				}))
			.build();

		templatedApi.model(MODEL);
		templatedApi.batchResults("b-1", "n/1");
		StepVerifier.create(templatedApi.videoContent(JOB, 1))
			.expectNextCount(1)
			.expectComplete()
			.verify(Duration.ofSeconds(5));

		templatedServer.verify();
		assertThat(sent.get().url()).hasToString("https://gateway.test/api/v1/videos/gen-vid-1/content?index=1");
	}

	@Test
	void endpointModelsNeverLeavesTheBaseUrl() {
		for (String endpoint : List.of("https://example.test", "//example.test", "images")) {
			assertThatThrownBy(() -> this.api.endpointModels(endpoint)).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Test
	void failuresNameTheEndpointWithoutTheId() {
		this.server.expect(requestTo(BASE_URL + "/videos/gen-vid-1"))
			.andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
				.body("{\"error\":{\"code\":404,\"message\":\"Not found\"}}"));

		assertThatThrownBy(() -> this.api.videoJob(JOB)).isInstanceOfSatisfying(OpenRouterHttpFailure.class,
				failure -> assertThat(failure.getEndpoint()).isEqualTo("/videos/{jobId}"));
		assertThatThrownBy(() -> this.api.model("no-slash")).isInstanceOf(IllegalArgumentException.class);
	}

}
