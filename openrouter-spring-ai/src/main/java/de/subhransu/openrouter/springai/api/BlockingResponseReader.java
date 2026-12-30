package de.subhransu.openrouter.springai.api;

import de.subhransu.openrouter.springai.errors.OpenRouterHttpExceptionFactory;
import de.subhransu.openrouter.springai.errors.OpenRouterLimitExceededException;
import de.subhransu.openrouter.springai.errors.OpenRouterProtocolException;
import java.io.ByteArrayInputStream;
import java.io.SequenceInputStream;
import java.util.Collections;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the body of a blocking response within the size limits, or throws the classified
 * error for an error status.
 *
 * @author Subhransu De
 */
final class BlockingResponseReader {

	private final ObjectMapper objectMapper;

	private final @Nullable BlockingResponseDecoder decoder;

	private final int maxResponseBodyBytes;

	private final int maxErrorBodyBytes;

	BlockingResponseReader(ObjectMapper objectMapper, boolean defaultMapper, int maxResponseBodyBytes,
			int maxErrorBodyBytes) {
		this.objectMapper = objectMapper;
		this.decoder = defaultMapper ? new BlockingResponseDecoder(objectMapper, maxResponseBodyBytes) : null;
		this.maxResponseBodyBytes = maxResponseBodyBytes;
		this.maxErrorBodyBytes = maxErrorBodyBytes;
	}

	byte[] bytes(String uri, ClientHttpResponse response, OpenRouterHttpExceptionFactory errors) throws IOException {
		return checkedBody(uri, response, errors).bytes();
	}

	<T> T read(String uri, ClientHttpResponse response, Class<T> responseType, OpenRouterHttpExceptionFactory errors)
			throws IOException {
		HttpStatusCode statusCode = response.getStatusCode();
		if (this.decoder != null && !statusCode.isError()) {
			return this.decoder.decode(uri, statusCode, response.getBody(), responseType);
		}
		return readBuffered(uri, response, responseType, errors);
	}

	private <T> T readBuffered(String uri, ClientHttpResponse response, Class<T> responseType,
			OpenRouterHttpExceptionFactory errors) throws IOException {
		BoundedBody body = checkedBody(uri, response, errors);
		try {
			T decoded = body.decode(this.objectMapper, responseType);
			if (decoded == null) {
				throw new OpenRouterProtocolException(OpenRouterProtocolException.Kind.EMPTY_BODY, uri,
						"Null OpenRouter " + uri + " response");
			}
			return decoded;
		}
		catch (JacksonException ex) {
			throw new OpenRouterProtocolException(OpenRouterProtocolException.Kind.DECODE, uri,
					"Failed to decode OpenRouter " + uri + " response", ex);
		}
	}

	/**
	 * Read a non-empty success body within the response limit, or throw the classified
	 * error for an error status.
	 */
	private BoundedBody checkedBody(String uri, ClientHttpResponse response, OpenRouterHttpExceptionFactory errors)
			throws IOException {
		HttpStatusCode statusCode = response.getStatusCode();
		int limit = statusCode.isError() ? this.maxErrorBodyBytes : this.maxResponseBodyBytes;
		BoundedBody body = BoundedBody.read(response.getBody(), limit);
		if (body.exceeded()) {
			if (statusCode.isError()) {
				String excerpt = new String(body.bytes(), StandardCharsets.UTF_8);
				throw errors.createErrorBodyLimit(uri, statusCode, excerpt, limit, limit + 1L);
			}
			throw new OpenRouterLimitExceededException(
					OpenRouterLimitExceededException.Limit.BLOCKING_RESPONSE_BODY_BYTES, limit, limit + 1L, uri,
					statusCode, null, null);
		}
		if (statusCode.isError()) {
			String errorBody = new String(body.bytes(), StandardCharsets.UTF_8);
			throw errors.create(uri, statusCode, response.getHeaders(), errorBody);
		}
		if (body.size() == 0) {
			throw new OpenRouterProtocolException(OpenRouterProtocolException.Kind.EMPTY_BODY, uri,
					"Empty OpenRouter " + uri + " response");
		}
		return body;
	}

	private record BoundedBody(List<byte[]> chunks, int size, boolean exceeded) {

		private static BoundedBody read(InputStream input, int limit) throws IOException {
			List<byte[]> chunks = new ArrayList<>();
			int size = 0;
			while (size <= limit) {
				int requested = Math.min(chunks.isEmpty() ? 1024 : 8192, limit + 1 - size);
				byte[] chunk = input.readNBytes(requested);
				if (chunk.length > 0) {
					chunks.add(chunk);
					size += chunk.length;
				}
				if (chunk.length < requested) {
					break;
				}
			}
			return new BoundedBody(chunks, size, size > limit);
		}

		private <T> T decode(ObjectMapper objectMapper, Class<T> responseType) throws IOException {
			return objectMapper.readValue(chunks.size() == 1 ? chunks.get(0) : bytes(), responseType);
		}

		private byte[] bytes() throws IOException {
			return new SequenceInputStream(
					Collections.enumeration(chunks.stream().map(ByteArrayInputStream::new).toList()))
				.readNBytes(exceeded ? size - 1 : size);
		}
	}

}
