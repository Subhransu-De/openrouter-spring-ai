package de.subhransu.openrouter.springai.api;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ImagesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.SpeechStreamEvent;
import de.subhransu.openrouter.springai.errors.OpenRouterTruncatedResponseException;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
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
			AtomicBoolean protocolTerminated = new AtomicBoolean();
			ObjectReader reader = this.eventBinder.reader(eventType);
			return eventData(events).concatMapIterable(this::streamPayloads)
				.map(String::trim)
				.map(line -> line.startsWith("data:") ? line.substring(5).trim() : line)
				.filter(StringUtils::hasText)
				// Termination belongs to the whole subscription, not an individual
				// payload.
				.takeWhile(line -> {
					if ("[DONE]".equals(line)) {
						// Responses and speech require their own terminal event before
						// transport EOF.
						if (eventType != ResponsesStreamEvent.class && eventType != SpeechStreamEvent.class) {
							protocolTerminated.set(true);
						}
						return false;
					}
					return true;
				})
				.map(line -> readEvent(line, reader, eventType, uri))
				.doOnNext(event -> {
					if (isTerminalEvent(event) || event instanceof ChatCompletionChunk chunk && chunk.error() != null) {
						protocolTerminated.set(true);
					}
				})
				// Preserve final metadata and errors for the model-layer mappers.
				.takeUntil(EventStreamDecoder::isTerminalEvent)
				.concatWith(Flux.defer(() -> !protocolTerminated.get()
						? Flux.error(new OpenRouterTruncatedResponseException(
								eventType.getSimpleName() + " stream ended before protocol termination"))
						: Flux.empty()));
		});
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

}
