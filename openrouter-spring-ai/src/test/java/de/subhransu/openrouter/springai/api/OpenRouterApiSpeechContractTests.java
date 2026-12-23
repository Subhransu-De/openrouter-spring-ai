package de.subhransu.openrouter.springai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.subhransu.openrouter.springai.api.dto.SpeechRequest;
import de.subhransu.openrouter.springai.api.dto.SpeechResponse;
import de.subhransu.openrouter.springai.api.dto.SpeechStreamEvent;
import de.subhransu.openrouter.springai.errors.OpenRouterHttpFailure;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import de.subhransu.openrouter.springai.errors.OpenRouterTruncatedResponseException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@Tag("api")
@Tag("api.request")
class OpenRouterApiSpeechContractTests {

	private static final String BASE_URL = "https://openrouter.test/api/v1";

	private static final String URI = BASE_URL + "/audio/speech";

	private final RestClient.Builder restClientBuilder = RestClient.builder();

	private final MockRestServiceServer server = MockRestServiceServer.bindTo(this.restClientBuilder).build();

	private final OpenRouterApi api = OpenRouterApi.builder()
		.apiKey("test-key")
		.baseUrl(BASE_URL)
		.restClientBuilder(this.restClientBuilder)
		.build();

	@Test
	void timingsComeBackWithADownloadUrl() {
		this.server.expect(requestTo(URI))
			.andExpect(jsonPath("$.output_delivery").value("url"))
			.andExpect(jsonPath("$.timestamp_granularities[0]").value("word"))
			.andRespond(withSuccess("""
					{"url":"https://example.test/a.mp3","expires_at":1748458800,"media_type":"audio/mpeg",
					 "words":[{"text":"Hello","start":0,"end":0.42}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(this.api
			.speechResponse(request().outputDelivery("url").timestampGranularities(List.of("word")).build()))
			.isEqualTo(new SpeechResponse(null, "audio/mpeg", "https://example.test/a.mp3", 1748458800L,
					List.of(new SpeechResponse.Timing("Hello", 0.0, 0.42)), null, null));
	}

	@Test
	void separatedTracksComeBackOneByOne() {
		this.server.expect(requestTo(URI))
			.andExpect(jsonPath("$.separate_tracks").value(true))
			.andRespond(withSuccess("""
					{"tracks":[{"type":"bgm","description":"music","audio":"AQID","media_type":"audio/mpeg"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(this.api.speechResponse(request().voice(null).separateTracks(true).build()).tracks())
			.containsExactly(new SpeechResponse.Track("bgm", "music", "AQID", "audio/mpeg", null, null));
	}

	@Test
	void bareAudioInPlaceOfAUrlIsReturnedAsBase64() {
		this.server.expect(requestTo(URI))
			.andRespond(withSuccess(new byte[] { 1, 2, 3 }, MediaType.parseMediaType("audio/mpeg")));

		assertThat(this.api.speechResponse(request().outputDelivery("url").build()))
			.isEqualTo(new SpeechResponse("AQID", "audio/mpeg", null, null, null, null, null));
	}

	@Test
	void aFailedRequestIsClassified() {
		this.server.expect(requestTo(URI))
			.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
				.body("{\"error\":{\"code\":400,\"message\":\"unknown voice\"}}"));

		assertThatThrownBy(() -> this.api.speechResponse(request().outputDelivery("url").build()))
			.isInstanceOf(OpenRouterHttpFailure.class)
			.hasMessageContaining("400 BAD_REQUEST");
	}

	@Test
	void eventsEndWithDoneOrErrorAndATruncatedStreamFails() {
		String delta = "data: {\"type\":\"speech.audio.delta\",\"audio\":\"AQID\"}\n\n";
		String timings = "data: {\"type\":\"speech.timestamps.delta\",\"words\":[{\"text\":\"Hi\",\"start\":0,\"end\":0.2}]}\n\n";
		String done = "data: {\"type\":\"speech.audio.done\",\"media_type\":\"audio/mpeg\",\"usage\":{\"input_characters\":2}}\n\n";
		String error = "data: {\"type\":\"error\",\"error\":{\"message\":\"provider failed\"}}\n\n";

		StepVerifier.create(events(delta + timings + done).speechEvents(request().streamFormat("sse").build()))
			.assertNext(event -> assertThat(event.audio()).isEqualTo("AQID"))
			.assertNext(event -> assertThat(event.words()).containsExactly(new SpeechResponse.Timing("Hi", 0.0, 0.2)))
			.assertNext(event -> {
				assertThat(event.type()).isEqualTo(SpeechStreamEvent.DONE);
				assertThat(event.usage()).containsEntry("input_characters", 2);
			})
			.expectComplete()
			.verify(Duration.ofSeconds(5));
		StepVerifier.create(events(delta + error).speechEvents(request().streamFormat("sse").build()))
			.expectNextCount(1)
			.assertNext(event -> assertThat(event.error().message()).isEqualTo("provider failed"))
			.expectComplete()
			.verify(Duration.ofSeconds(5));
		for (String truncated : List.of(delta, delta + "data: [DONE]\n\n")) {
			StepVerifier.create(events(truncated).speechEvents(request().streamFormat("sse").build()))
				.expectNextCount(1)
				.expectError(OpenRouterTruncatedResponseException.class)
				.verify(Duration.ofSeconds(5));
		}
	}

	@Test
	void eventsAreNotMistakenForAudioBytes() {
		StepVerifier.create(events("data: {}\n\n").speechStream(request().streamFormat("sse").build()))
			.expectError(OpenRouterProtocolException.class)
			.verify(Duration.ofSeconds(5));
	}

	@Test
	void jsonWithoutAudioIsNotASuccess() {
		this.server.expect(requestTo(URI))
			.andRespond(withSuccess("{\"error\":{\"message\":\"Failed\"}}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> this.api.speechResponse(request().outputDelivery("url").build()))
			.isInstanceOf(OpenRouterProtocolException.class)
			.hasMessageContaining("requires audio, url or tracks");
	}

	@Test
	void eventsAreNotReturnedAsBase64Audio() {
		this.server.expect(requestTo(URI)).andRespond(withSuccess("data: {}\n\n", MediaType.TEXT_EVENT_STREAM));

		assertThatThrownBy(() -> this.api.speechResponse(request().streamFormat("sse").build()))
			.isInstanceOf(OpenRouterProtocolException.class);
	}

	private static OpenRouterApi events(String body) {
		return OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl(BASE_URL)
			.webClientBuilder(WebClient.builder()
				.exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.OK)
					.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
					.body(body)
					.build())))
			.build();
	}

	private static SpeechRequest.Builder request() {
		return SpeechRequest.builder().model("synthetic/speech").input("Hello").voice("alloy");
	}

}
