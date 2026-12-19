package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.chat.OpenRouterMetadata;
import de.subhransu.openrouter.springai.api.dto.ToolCall;
import de.subhransu.openrouter.springai.support.OptionSnapshots;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Opaque response extensions are exposed for inspection, never automatically replayed.
 *
 * @author OpenRouter Spring AI contributors
 */
final class ExtensionMetadata {

	static final String MESSAGE = OpenRouterMetadata.MESSAGE_EXTENSIONS;

	static final String CHOICE = OpenRouterMetadata.CHOICE_EXTENSIONS;

	static final String TOOLS = OpenRouterMetadata.TOOL_CALL_EXTENSIONS;

	static final String RESPONSE = OpenRouterMetadata.CHAT_COMPLETION_EXTENSIONS;

	private ExtensionMetadata() {
	}

	static void put(Map<String, Object> metadata, @Nullable Map<String, @Nullable Object> message,
			@Nullable Map<String, @Nullable Object> choice, @Nullable List<? extends @Nullable ToolCall> calls) {
		if (message != null && !message.isEmpty()) {
			metadata.put(MESSAGE, message);
		}
		if (choice != null && !choice.isEmpty()) {
			metadata.put(CHOICE, choice);
		}
		Map<String, @Nullable Object> tools = new LinkedHashMap<>();
		if (calls != null) {
			for (ToolCall call : calls) {
				if (call != null && !call.extensions().isEmpty()) {
					String key = call.id() != null ? call.id() : String.valueOf(call.index());
					tools.put(key, call.extensions());
				}
			}
		}
		if (!tools.isEmpty()) {
			metadata.put(TOOLS, OptionSnapshots.map(tools));
		}
	}

	static boolean merges(String key) {
		return MESSAGE.equals(key) || CHOICE.equals(key) || TOOLS.equals(key);
	}

	static void putStringKeys(Map<String, @Nullable Object> target, @Nullable Map<?, ?> source) {
		if (source != null) {
			source.forEach((key, value) -> {
				if (key instanceof String name) {
					target.put(name, value);
				}
			});
		}
	}

	/**
	 * An extension map of one streamed choice, merged chunk by chunk in place. Later
	 * values win, except that message annotations and choice logprobs entries append.
	 */
	static final class Merged {

		private final String key;

		private final Map<String, @Nullable Object> values = new LinkedHashMap<>();

		private @Nullable List<@Nullable Object> annotations;

		private @Nullable Map<String, @Nullable Object> logprobs;

		private @Nullable List<@Nullable Object> content;

		private @Nullable List<@Nullable Object> refusal;

		Merged(String key, Map<?, ?> first) {
			this.key = key;
			add(first);
		}

		void add(Map<?, ?> later) {
			putStringKeys(this.values, later);
			if (MESSAGE.equals(this.key) && later.containsKey("annotations")) {
				// Only message annotations have incremental semantics. Identically named
				// fields at other wire locations remain opaque, with latest-value
				// precedence.
				Object incoming = later.get("annotations");
				this.annotations = incoming instanceof List<?>
						? append(this.values, "annotations", this.annotations, incoming) : null;
			}
			else if (CHOICE.equals(this.key) && later.containsKey("logprobs")) {
				addLogprobs(later.get("logprobs"));
			}
		}

		private void addLogprobs(@Nullable Object incoming) {
			Map<String, @Nullable Object> merged = this.logprobs;
			if (incoming == null) {
				// A null keeps the logprobs already received.
				if (merged != null) {
					this.values.put("logprobs", merged);
				}
			}
			else if (incoming instanceof Map<?, ?> later) {
				if (merged == null) {
					merged = new LinkedHashMap<>();
					this.logprobs = merged;
				}
				putStringKeys(merged, later);
				this.content = append(merged, "content", this.content, later.get("content"));
				this.refusal = append(merged, "refusal", this.refusal, later.get("refusal"));
				this.values.put("logprobs", merged);
			}
			else {
				this.logprobs = null;
				this.content = null;
				this.refusal = null;
			}
		}

		// The owned list keeps earlier entries, as the wire sends each entry once.
		private static @Nullable List<@Nullable Object> append(Map<String, @Nullable Object> target, String key,
				@Nullable List<@Nullable Object> owned, @Nullable Object incoming) {
			List<@Nullable Object> entries = owned;
			if (incoming instanceof List<?> additional) {
				if (entries == null) {
					entries = new ArrayList<>(additional);
				}
				else {
					entries.addAll(additional);
				}
			}
			if (entries != null) {
				target.put(key, entries);
			}
			return entries;
		}

		Map<String, @Nullable Object> snapshot() {
			return OptionSnapshots.map(this.values);
		}

	}

}
