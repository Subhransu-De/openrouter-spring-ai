package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.chat.OpenRouterMetadata;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import de.subhransu.openrouter.springai.api.dto.ResponsesOutputItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Provider reasoning is opaque conversation state; preserve its wire order.
// Deprecated keys: still written for one release, read when a message has no parts.
@SuppressWarnings("removal")
final class ReasoningMetadata {

	static final String REASONING = OpenRouterMetadata.REASONING;

	static final String DETAILS = OpenRouterMetadata.REASONING_DETAILS;

	static final String RESPONSES_OUTPUT_ITEMS = OpenRouterMetadata.RESPONSES_OUTPUT_ITEMS;

	static final String RESPONSES_ITEMS = OpenRouterMetadata.RESPONSES_REASONING_ITEMS;

	private ReasoningMetadata() {
	}

	static Map<String, Object> chat(@Nullable String reasoning, @Nullable List<? extends @Nullable JsonNode> details) {
		Map<String, Object> metadata = new LinkedHashMap<>();
		if (reasoning != null) {
			metadata.put(REASONING, reasoning);
		}
		if (details != null) {
			metadata.put(DETAILS, ResponseValues.CHAT_COMPLETIONS.items(details, "reasoning detail"));
		}
		return metadata;
	}

	static @Nullable List<@Nullable JsonNode> details(Map<String, Object> metadata) {
		if (!(metadata.get(DETAILS) instanceof List<?> raw)) {
			return null;
		}
		List<@Nullable JsonNode> result = new ArrayList<>(raw.size());
		for (Object item : raw) {
			result.add(item instanceof JsonNode node ? node : null);
		}
		return result;
	}

	static Map<String, Object> responses(@Nullable List<? extends @Nullable ResponsesOutputItem> output) {
		Map<String, Object> metadata = new LinkedHashMap<>();
		if (output != null) {
			metadata.put(RESPONSES_OUTPUT_ITEMS, ResponseValues.RESPONSES.items(output, "output item"));
			List<ResponsesOutputItem> items = ResponseValues.RESPONSES.<ResponsesOutputItem>items(output, "output item")
				.stream()
				.filter(item -> "reasoning".equals(item.type()))
				.toList();
			if (!items.isEmpty()) {
				metadata.put(RESPONSES_ITEMS, items);
			}
			StringBuilder text = new StringBuilder();
			items.forEach(item -> appendText(item, text));
			if (!text.isEmpty()) {
				metadata.put(REASONING, text.toString());
			}
		}
		return metadata;
	}

	private static void appendText(ResponsesOutputItem item, StringBuilder text) {
		JsonNode raw = item.rawItem();
		if (item.content() != null) {
			ResponseValues.RESPONSES.items(item.content(), "reasoning content")
				.stream()
				.filter(content -> "reasoning_text".equals(content.type()) && content.text() != null)
				.forEach(content -> text.append(content.text()));
		}
		else if (raw != null) {
			JsonNode parts = raw.hasNonNull("content") ? raw.get("content") : raw.get("summary");
			if (parts != null && parts.isArray()) {
				for (JsonNode part : parts) {
					if (part.hasNonNull("text")) {
						text.append(part.get("text").asString());
					}
				}
			}
		}
	}

	/**
	 * The metadata of one streamed choice. A chunk's message carries only that chunk's
	 * metadata, and the finishing chunk carries the whole choice's, built once: a
	 * snapshot on every chunk would copy everything received so far, so a stream would
	 * cost the square of its length. Spring AI's {@code MessageAggregator} keeps the last
	 * value of each metadata key, so the aggregated message gets the whole choice's.
	 */
	static final class Accumulator {

		// Strings are kept as Text, lists as Items and extension maps as
		// ExtensionMetadata.Merged; reasoning details as their unmerged fragments.
		private final Map<String, Object> metadata = new LinkedHashMap<>();

		void clear() {
			this.metadata.clear();
		}

		Map<String, Object> replace(Map<String, Object> complete) {
			complete.forEach((key, value) -> this.metadata.put(key, open(key, value)));
			return snapshot();
		}

		Map<String, Object> append(Map<String, Object> delta, boolean finished) {
			delta.forEach(this::add);
			return finished ? snapshot() : delta;
		}

		private void add(String key, Object value) {
			Object earlier = this.metadata.get(key);
			if (earlier instanceof ExtensionMetadata.Merged merged && value instanceof Map<?, ?> later) {
				merged.add(later);
			}
			else if (earlier instanceof Text text && value instanceof String later) {
				text.value.append(later);
			}
			else if (earlier instanceof Items items && value instanceof List<?> later) {
				items.values.addAll(later);
			}
			else {
				this.metadata.put(key, open(key, value));
			}
		}

		private static Object open(String key, Object value) {
			if (value instanceof Map<?, ?> map && ExtensionMetadata.merges(key)) {
				return new ExtensionMetadata.Merged(key, map);
			}
			if (value instanceof String text) {
				return new Text(text);
			}
			return value instanceof List<?> list ? new Items(list) : value;
		}

		private Map<String, Object> snapshot() {
			Map<String, Object> snapshot = new LinkedHashMap<>();
			this.metadata.forEach((key, value) -> {
				if (value instanceof ExtensionMetadata.Merged merged) {
					snapshot.put(key, merged.snapshot());
				}
				else if (value instanceof Text text) {
					snapshot.put(key, text.value.toString());
				}
				else if (value instanceof Items items) {
					snapshot.put(key, Collections.unmodifiableList(new ArrayList<>(items.values)));
				}
				else {
					snapshot.put(key, value);
				}
			});
			if (snapshot.containsKey(DETAILS)) {
				snapshot.put(DETAILS, ReasoningDetailsMerger.merge(null, details(snapshot)));
			}
			return snapshot;
		}

	}

	// A string value of a streamed choice, appended to in place.
	private static final class Text {

		private final StringBuilder value;

		private Text(String first) {
			this.value = new StringBuilder(first);
		}

	}

	// A list value of a streamed choice, appended to in place.
	private static final class Items {

		private final List<@Nullable Object> values;

		private Items(List<?> first) {
			this.values = new ArrayList<>(first);
		}

	}

}
