package de.subhransu.openrouter.springai.starter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import de.subhransu.openrouter.springai.api.OpenRouterApi;
import de.subhransu.openrouter.springai.api.OpenRouterRequestMode;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ChatMessage;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.chat.OpenRouterChatModel;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import io.netty.buffer.Unpooled;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.netty.DisposableServer;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.server.HttpServer;
import reactor.netty.resources.ConnectionProvider;

/**
 * Real-socket HTTP/1.1 connection-reuse regression tests for SSE streams. A mock
 * {@code ExchangeFunction} does not exercise the Reactor Netty connection pool, so these
 * tests verify against a loopback {@link HttpServer} that completed Chat Completions and
 * Responses streams drain EOF promptly and return their socket to the pool instead of
 * opening a fresh TCP connection on every call.
 */
@Tag("streaming")
@Tag("streaming.lifecycle")
class OpenRouterStreamConnectionReuseTests {

	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private static final String LOOPBACK = "127.0.0.1";

	private static final String CHAT_SSE = """
			data: {"id":"gen-1","object":"chat.completion.chunk","model":"synthetic","choices":[{"index":0,"delta":{"content":"hello"},"finish_reason":"stop"}]}

			data: [DONE]

			""";

	private static final String RESPONSES_SSE = """
			data: {"type":"response.output_text.delta","delta":"hello"}

			data: {"type":"response.completed","response":{"id":"resp-1","status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"hello"}]}]}}

			data: [DONE]

			""";

	@Test
	void sequentialChatStreamsReuseHttp11Connection() {
		Set<Integer> peerPorts = ConcurrentHashMap.newKeySet();
		AtomicInteger requests = new AtomicInteger();
		DisposableServer server = HttpServer.create().host("127.0.0.1").port(0).handle((req, res) -> {
			requests.incrementAndGet();
			InetSocketAddress remote = req.remoteAddress();
			if (remote != null) {
				peerPorts.add(remote.getPort());
			}
			return res.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
				.send(Flux.just(Unpooled.copiedBuffer(CHAT_SSE, StandardCharsets.UTF_8)));
		}).bindNow(TIMEOUT);
		ConnectionProvider pool = ConnectionProvider.builder("chat-reuse-test").maxConnections(8).build();
		try {
			OpenRouterApi api = apiFor(server, pool);
			ChatCompletionRequest request = chatRequest();
			// Warm-up plus sequential measured calls.
			for (int i = 0; i < 10; i++) {
				var chunks = api.chatCompletionStream(request).collectList().block(TIMEOUT);
				assertThat(chunks).hasSize(1);
			}
			assertThat(requests).hasValue(10);
			// Before bounded EOF drain, Reactor Netty opened 10 distinct connections.
			assertThat(peerPorts.size()).isLessThanOrEqualTo(2);
		}
		finally {
			pool.disposeLater().block(TIMEOUT);
			server.disposeNow(TIMEOUT);
		}
	}

	@Test
	void sequentialResponsesStreamsWithTrailingDoneReuseHttp11Connection() {
		Set<Integer> peerPorts = ConcurrentHashMap.newKeySet();
		AtomicInteger requests = new AtomicInteger();
		DisposableServer server = HttpServer.create().host("127.0.0.1").port(0).handle((req, res) -> {
			requests.incrementAndGet();
			InetSocketAddress remote = req.remoteAddress();
			if (remote != null) {
				peerPorts.add(remote.getPort());
			}
			return res.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
				.send(Flux.just(Unpooled.copiedBuffer(RESPONSES_SSE, StandardCharsets.UTF_8)));
		}).bindNow(TIMEOUT);
		ConnectionProvider pool = ConnectionProvider.builder("responses-reuse-test").maxConnections(8).build();
		try {
			OpenRouterApi api = apiFor(server, pool);
			ResponsesRequest request = ResponsesRequest.builder().model("synthetic").input("hi").stream(true).build();
			for (int i = 0; i < 10; i++) {
				var events = api.responsesStream(request).collectList().block(TIMEOUT);
				assertThat(events).hasSize(2);
			}
			assertThat(requests).hasValue(10);
			assertThat(peerPorts.size()).isLessThanOrEqualTo(2);
		}
		finally {
			pool.disposeLater().block(TIMEOUT);
			server.disposeNow(TIMEOUT);
		}
	}

	@Test
	void chatModelResponsesStreamsReuseHttp11ConnectionThroughStreamBudget() {
		Set<Integer> peerPorts = ConcurrentHashMap.newKeySet();
		AtomicInteger requests = new AtomicInteger();
		DisposableServer server = HttpServer.create().host(LOOPBACK).port(0).handle((req, res) -> {
			requests.incrementAndGet();
			InetSocketAddress remote = req.remoteAddress();
			if (remote != null) {
				peerPorts.add(remote.getPort());
			}
			return res.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
				.send(Flux.just(Unpooled.copiedBuffer(RESPONSES_SSE, StandardCharsets.UTF_8)));
		}).bindNow(TIMEOUT);
		ConnectionProvider pool = ConnectionProvider.builder("chat-model-responses-reuse-test")
			.maxConnections(8)
			.build();
		try {
			OpenRouterChatModel model = OpenRouterChatModel.builder().openRouterApi(apiFor(server, pool)).build();
			OpenRouterChatOptions options = OpenRouterChatOptions.builder()
				.model("synthetic")
				.requestMode(OpenRouterRequestMode.RESPONSES)
				.build();
			for (int i = 0; i < 10; i++) {
				var responses = model.stream(new Prompt("hi", options)).collectList().block(TIMEOUT);
				assertThat(responses).hasSize(2);
			}
			assertThat(requests).hasValue(10);
			assertThat(peerPorts.size()).isLessThanOrEqualTo(2);
		}
		finally {
			pool.disposeLater().block(TIMEOUT);
			server.disposeNow(TIMEOUT);
		}
	}

	@Test
	void heldOpenBodyAfterDoneStillCompletesPromptlyAndEarlyCancelStopsImmediately() {
		DisposableServer server = HttpServer.create()
			.host(LOOPBACK)
			.port(0)
			.handle((req, res) -> res.header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
				.send(Flux.just(Unpooled.copiedBuffer(CHAT_SSE, StandardCharsets.UTF_8)).concatWith(Flux.never())))
			.bindNow(TIMEOUT);
		ConnectionProvider pool = ConnectionProvider.builder("open-body-test").maxConnections(8).build();
		try {
			OpenRouterApi api = apiFor(server, pool);
			assertThat(api.chatCompletionStream(chatRequest()).collectList().block(Duration.ofSeconds(2))).hasSize(1);
			assertThat(api.chatCompletionStream(chatRequest()).take(1).collectList().block(Duration.ofSeconds(2)))
				.hasSize(1);
		}
		finally {
			pool.disposeLater().block(TIMEOUT);
			server.disposeNow(TIMEOUT);
		}
	}

	private static OpenRouterApi apiFor(DisposableServer server, ConnectionProvider pool) {
		HttpClient httpClient = HttpClient.create(pool);
		return OpenRouterApi.builder()
			.apiKey("test-key")
			.baseUrl("http://" + LOOPBACK + ":" + server.port() + "/api/v1")
			.webClientBuilder(WebClient.builder().clientConnector(new ReactorClientHttpConnector(httpClient)))
			.timeout(TIMEOUT)
			.build();
	}

	private static ChatCompletionRequest chatRequest() {
		return ChatCompletionRequest.builder()
			.model("synthetic")
			.messages(List.of(new ChatMessage("user", "hi", null, null, null)))
			.stream(true)
			.build();
	}

}
