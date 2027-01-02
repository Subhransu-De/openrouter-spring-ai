package de.subhransu.openrouter.springai.api;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ImagesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.SpeechStreamEvent;
import de.subhransu.openrouter.springai.errors.OpenRouterTruncatedResponseException;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.core.publisher.SynchronousSink;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.DeserializationFeature;

/**
 * Decodes the server-sent events of every OpenRouter stream and fails a stream that ends
 * before the protocol says it does.
 *
 * @author Subhransu De
 */
final class EventStreamDecoder {

	// Allow the transport a brief window to deliver the HTTP body EOF after protocol
	// termination so HTTP/1.1 keep-alive connections return to the pool instead of being
	// torn down by an immediate upstream cancel.
	private static final Duration EOF_DRAIN_GRACE = Duration.ofMillis(25);

	private final ObjectMapper objectMapper;

	private final boolean defaultMapper;

	private final StreamEventBinder eventBinder;

	EventStreamDecoder(ObjectMapper objectMapper, boolean defaultMapper) {
		this.objectMapper = objectMapper;
		this.defaultMapper = defaultMapper;
		this.eventBinder = new StreamEventBinder(objectMapper, defaultMapper);
	}

	private static Flux<String> eventData(Flux<ServerSentEvent<String>> events) {
		return events.<String>handle((event, sink) -> {
			String data = event.data();
			if (StringUtils.hasText(data)) {
				sink.next(data);
			}
		});
	}

	// Spring owns SSE framing. Only split the legacy coalesced-line format when
	// its first line is already a complete JSON object (or a raw data: line).
	private List<String> streamPayloads(String payload) {
		String data = payload.trim();
		int newline = data.indexOf('\n');
		if (newline < 0) {
			return List.of(data);
		}
		String firstLine = data.substring(0, newline).trim();
		if (this.defaultMapper && "{".equals(firstLine)) {
			return List.of(data);
		}
		if (!firstLine.startsWith("data:") && !"[DONE]".equals(firstLine)) {
			try {
				if (!this.objectMapper.reader()
					.with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
					.readTree(firstLine)
					.isObject()) {
					return List.of(data);
				}
			}
			catch (JacksonException ex) {
				return List.of(data);
			}
		}
		return Arrays.asList(data.split("\n"));
	}

	<T> Flux<T> decode(Flux<ServerSentEvent<String>> events, Class<T> eventType, String uri) {
		return Flux.defer(() -> {
			StreamState state = new StreamState(eventType);
			ObjectReader reader = this.eventBinder.reader(eventType);
			return eventData(events).concatMapIterable(this::streamPayloads)
				.map(String::trim)
				.map(line -> line.startsWith("data:") ? line.substring(5).trim() : line)
				.filter(StringUtils::hasText)
				.<T>handle((line, sink) -> handleLine(line, reader, eventType, uri, state, sink))
				.takeUntilOther(state.drain.asMono().delayElement(EOF_DRAIN_GRACE))
				.onErrorResume(error -> state.stopDecoding.get() ? Flux.empty() : Flux.error(error))
				.concatWith(Flux.defer(() -> !state.protocolTerminated.get()
						? Flux.error(new OpenRouterTruncatedResponseException(
								eventType.getSimpleName() + " stream ended before protocol termination"))
						: Flux.empty()));
		});
	}

	// Termination belongs to the whole subscription, not an individual payload. After
	// protocol termination, stop decoding and let normal HTTP EOF arrive within
	// EOF_DRAIN_GRACE so the connection can be reused; any trailing payload (other than
	// one trailing [DONE] marker after a typed terminal event) or deadline expiry cancels
	// upstream promptly.
	private <T> void handleLine(String line, @Nullable ObjectReader reader, Class<T> eventType, String uri,
			StreamState state, SynchronousSink<T> sink) {
		if (state.stopDecoding.get()) {
			if (!"[DONE]".equals(line) || !state.trailingDoneSeen.compareAndSet(false, true)) {
				sink.complete();
			}
			return;
		}
		if ("[DONE]".equals(line)) {
			if (state.requiresTypedTerminal) {
				sink.complete();
				return;
			}
			state.completeAfterDone();
			return;
		}
		T event = readEvent(line, reader, eventType, uri);
		if (event instanceof ChatCompletionChunk chunk && chunk.error() != null) {
			state.protocolTerminated.set(true);
		}
		// Preserve final metadata and errors for the model-layer mappers.
		sink.next(event);
		if (isTerminalEvent(event)) {
			state.completeAfterTypedTerminal();
		}
	}

	private static boolean isTerminalEvent(Object event) {
		if (event instanceof ResponsesStreamEvent response) {
			var type = response.type();
			return "response.completed".equals(type) || "response.failed".equals(type)
					|| "response.incomplete".equals(type) || "error".equals(type)
					|| type != null && type.endsWith(".error");
		}
		if (event instanceof SpeechStreamEvent speech) {
			return SpeechStreamEvent.DONE.equals(speech.type()) || SpeechStreamEvent.ERROR.equals(speech.type());
		}
		// A completed image is not the end of the request; image SSE ends at [DONE].
		return event instanceof ImagesStreamEvent image && ImagesStreamEvent.ERROR.equals(image.type());
	}

	private <T> T readEvent(String line, @Nullable ObjectReader reader, Class<T> eventType, String uri) {
		try {
			T event = this.eventBinder.bind(line, reader, eventType, uri);
			if (event instanceof ResponsesStreamEvent response && "response.done".equals(response.type())) {
				throw new OpenRouterProtocolException(OpenRouterProtocolException.Kind.CONTRACT, uri,
						"Legacy response.done is unsupported; expected response.completed, "
								+ "response.incomplete, or response.failed");
			}
			if (event instanceof ChatCompletionChunk chunk) {
				StreamEventBinder.validateChunk(chunk, uri);
			}
			return event;
		}
		catch (JacksonException ex) {
			throw new OpenRouterProtocolException(OpenRouterProtocolException.Kind.DECODE, uri,
					"Failed to decode OpenRouter stream chunk", ex);
		}
	}

	private static final class StreamState {

		private final boolean requiresTypedTerminal;

		private final AtomicBoolean protocolTerminated = new AtomicBoolean();

		private final AtomicBoolean stopDecoding = new AtomicBoolean();

		private final AtomicBoolean trailingDoneSeen = new AtomicBoolean();

		private final Sinks.One<Boolean> drain = Sinks.one();

		private StreamState(Class<?> eventType) {
			// Responses and speech require their own terminal event before transport EOF.
			this.requiresTypedTerminal = eventType == ResponsesStreamEvent.class
					|| eventType == SpeechStreamEvent.class;
		}

		private void completeAfterDone() {
			this.protocolTerminated.set(true);
			this.stopDecoding.set(true);
			this.trailingDoneSeen.set(true);
			this.drain.tryEmitValue(Boolean.TRUE);
		}

		private void completeAfterTypedTerminal() {
			this.protocolTerminated.set(true);
			this.stopDecoding.set(true);
			this.drain.tryEmitValue(Boolean.TRUE);
		}

	}

}
