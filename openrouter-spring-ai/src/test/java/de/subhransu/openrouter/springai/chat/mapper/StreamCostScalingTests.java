package de.subhransu.openrouter.springai.chat.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.errors.OpenRouterDiagnosticSanitizer;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

/**
 * Every streamed chunk must cost the same, however long the stream. Streaming four times
 * as many chunks must allocate about four times as much; a path that copies everything
 * received so far into each chunk allocates about sixteen times as much. Allocation,
 * unlike time, does not depend on the machine's load.
 */
@Tag("streaming")
@Tag("streaming.limits")
class StreamCostScalingTests {

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final int CHUNKS = 1000;

	private static final double MAX_RATIO = 6;

	private static final long UNLIMITED = Long.MAX_VALUE / 4;

	private static final String TEXT = "0123456789abcdef".repeat(4);

	private static final String CHOICE = "{\"id\":\"gen-1\",\"model\":\"m\",\"choices\":[{\"index\":0,";

	private static final String STOP = CHOICE + "\"delta\":{},\"finish_reason\":\"stop\"}]}";

	@ParameterizedTest(name = "{0}")
	@MethodSource("paths")
	void allocationGrowsLinearlyWithTheChunkCount(Function<Integer, Flux<?>> stream) {
		var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
		allocated(threads, stream, CHUNKS);
		allocated(threads, stream, CHUNKS * 4);
		double ratio = (double) allocated(threads, stream, CHUNKS * 4) / allocated(threads, stream, CHUNKS);
		assertThat(ratio).as("allocation of %d chunks over %d chunks", CHUNKS * 4, CHUNKS).isLessThan(MAX_RATIO);
	}

	private static long allocated(com.sun.management.ThreadMXBean threads, Function<Integer, Flux<?>> stream,
			int chunks) {
		long least = Long.MAX_VALUE;
		for (int run = 0; run < 3; run++) {
			Flux<?> events = stream.apply(chunks);
			long before = threads.getCurrentThreadAllocatedBytes();
			events.blockLast(Duration.ofMinutes(1));
			least = Math.min(least, threads.getCurrentThreadAllocatedBytes() - before);
		}
		return least;
	}

	static Stream<Named<Function<Integer, Flux<?>>>> paths() {
		return Stream.of(chat("chat text", "{\"content\":\"" + TEXT + "\"}"),
				chat("chat reasoning", "{\"reasoning\":\"" + TEXT + "\"}"),
				chat("chat reasoning details",
						"{\"reasoning_details\":[{\"type\":\"reasoning.text\",\"text\":\"" + TEXT
								+ "\",\"format\":\"unknown\",\"index\":0}]}"),
				chat("chat refusal", "{\"refusal\":\"" + TEXT + "\"}"),
				chat("chat annotations",
						"{\"content\":\"a\",\"annotations\":[{\"type\":\"url_citation\",\"url_citation\":{\"url\":\""
								+ TEXT + "\"}}]}"),
				chat("chat logprobs",
						"{\"content\":\"a\"},\"logprobs\":{\"content\":[{\"token\":\"" + TEXT
								+ "\",\"logprob\":-0.1,\"bytes\":[97],\"top_logprobs\":[]}]}"),
				toolCallArguments(), responses("responses text", "response.output_text.delta"),
				responses("responses reasoning", "response.reasoning_text.delta"),
				responses("responses refusal", "response.refusal.delta"));
	}

	private static Named<Function<Integer, Flux<?>>> chat(String name, String delta) {
		ChatCompletionChunk chunk = chunk(CHOICE + "\"delta\":" + delta + "}]}");
		ChatCompletionChunk stop = chunk(STOP);
		return Named.of(name, chunks -> chatStream(repeat(chunk, chunks, stop)));
	}

	private static Named<Function<Integer, Flux<?>>> toolCallArguments() {
		ChatCompletionChunk start = chunk(CHOICE + "\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call-1\","
				+ "\"type\":\"function\",\"function\":{\"name\":\"f\",\"arguments\":\"{\\\"q\\\":\\\"\"}}]}}]}");
		ChatCompletionChunk fragment = chunk(CHOICE + "\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":"
				+ "{\"arguments\":\"" + TEXT + "\"}}]}}]}");
		ChatCompletionChunk end = chunk(CHOICE + "\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":"
				+ "{\"arguments\":\"\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}]}");
		return Named.of("chat tool-call arguments", chunks -> {
			List<ChatCompletionChunk> stream = new ArrayList<>();
			stream.add(start);
			stream.addAll(repeat(fragment, chunks, end));
			return chatStream(stream);
		});
	}

	private static Flux<?> chatStream(List<ChatCompletionChunk> chunks) {
		return ResponseMappers.chatStreaming(UNLIMITED, 1)
			.map(Flux.fromIterable(chunks), new OpenRouterStreamingToolCallAggregator(JSON, UNLIMITED,
					Integer.MAX_VALUE, Duration.ofMinutes(1)), null);
	}

	private static Named<Function<Integer, Flux<?>>> responses(String name, String type) {
		ResponsesStreamEvent delta = JSON.readValue(
				"{\"type\":\"" + type + "\",\"output_index\":0,"
						+ "\"content_index\":0,\"item_id\":\"item-1\",\"delta\":\"" + TEXT + "\"}",
				ResponsesStreamEvent.class);
		return Named.of(name,
				chunks -> new OpenRouterResponsesStreamingResponseMapper(JSON, UNLIMITED, Integer.MAX_VALUE,
						Duration.ofMinutes(1), OpenRouterDiagnosticSanitizer.keyless())
					.map(Flux.fromIterable(Collections.nCopies(chunks, delta))));
	}

	private static <T> List<T> repeat(T value, int times, T last) {
		List<T> values = new ArrayList<>(Collections.nCopies(times, value));
		values.add(last);
		return values;
	}

	private static ChatCompletionChunk chunk(String json) {
		return JSON.readValue(json, ChatCompletionChunk.class);
	}

}
