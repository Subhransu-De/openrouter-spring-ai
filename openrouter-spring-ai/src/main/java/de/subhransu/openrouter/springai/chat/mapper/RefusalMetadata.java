package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.chat.OpenRouterMetadata;
import java.util.Objects;
import de.subhransu.openrouter.springai.api.dto.ResponsesContent;
import de.subhransu.openrouter.springai.api.dto.ResponsesOutputItem;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

final class RefusalMetadata {

	static final String REFUSAL = OpenRouterMetadata.REFUSAL;

	private RefusalMetadata() {
	}

	static void put(Map<String, Object> metadata, @Nullable String refusal) {
		if (refusal != null) {
			metadata.put(REFUSAL, refusal);
		}
	}

	static @Nullable String responses(@Nullable List<? extends @Nullable ResponsesOutputItem> output) {
		if (output == null) {
			return null;
		}
		String refusal = null;
		for (ResponsesOutputItem item : ResponseValues.RESPONSES.items(output, "output item")) {
			if (!"message".equals(item.type()) || item.content() == null) {
				continue;
			}
			for (ResponsesContent part : ResponseValues.RESPONSES.items(item.content(), "message content")) {
				if ("refusal".equals(part.type())) {
					refusal = (refusal != null ? refusal : "") + (part.refusal() != null ? part.refusal() : "");
				}
			}
		}
		return refusal;
	}

	/**
	 * The refusal of one Responses stream. An event carries only its own refusal text,
	 * and a finished item or response the whole refusal so far: joining it on every event
	 * would make a stream cost the square of its length.
	 */
	static final class Accumulator {

		private final Map<Integer, Map<Integer, StringBuilder>> parts = new TreeMap<>();

		void clear() {
			this.parts.clear();
		}

		@Nullable String update(ResponsesStreamEvent event) {
			var item = event.item();
			int outputIndex = Objects.requireNonNullElse(event.outputIndex(), 0);
			int contentIndex = Objects.requireNonNullElse(event.contentIndex(), 0);
			if ("response.refusal.delta".equals(event.type())) {
				String delta = event.delta() != null ? event.delta() : "";
				this.parts.computeIfAbsent(outputIndex, key -> new TreeMap<>())
					.computeIfAbsent(contentIndex, key -> new StringBuilder())
					.append(delta);
				return delta;
			}
			String done = "response.refusal.done".equals(event.type()) ? event.refusal() : null;
			if (done != null) {
				this.parts.computeIfAbsent(outputIndex, key -> new TreeMap<>())
					.put(contentIndex, new StringBuilder(done));
				return done;
			}
			boolean itemDone = false;
			if ("response.output_item.done".equals(event.type()) && item != null) {
				itemDone = true;
				// The terminal output places an item done without an output index.
				if (event.outputIndex() != null) {
					snapshot(outputIndex, item);
				}
			}
			return terminal(event) || itemDone ? refusal() : null;
		}

		private @Nullable String refusal() {
			if (this.parts.isEmpty()) {
				return null;
			}
			StringBuilder refusal = new StringBuilder();
			this.parts.values().forEach(part -> part.values().forEach(refusal::append));
			return refusal.toString();
		}

		/**
		 * The message item with each refusal it omits filled in from the stream, so that
		 * a sparse snapshot replays the explanation already received.
		 */
		ResponsesOutputItem reconcile(int outputIndex, ResponsesOutputItem item) {
			Map<Integer, StringBuilder> received = this.parts.get(outputIndex);
			JsonNode raw = item.rawItem();
			if (received == null || raw == null || !raw.path("content").isArray()) {
				return item;
			}
			ObjectNode reconciled = (ObjectNode) raw.deepCopy();
			ArrayNode parts = (ArrayNode) reconciled.get("content");
			boolean changed = false;
			for (int index = 0; index < parts.size(); index++) {
				StringBuilder refusal = received.get(index);
				if (parts.get(index) instanceof ObjectNode part && "refusal".equals(part.path("type").asString(""))
						&& !part.hasNonNull("refusal") && refusal != null && !refusal.isEmpty()) {
					part.put("refusal", refusal.toString());
					changed = true;
				}
			}
			return changed ? new ResponsesOutputItem(item.id(), item.type(), item.status(), item.role(), item.content(),
					item.callId(), item.name(), item.arguments(), item.result(), item.outputFormat(), reconciled)
					: item;
		}

		private boolean terminal(ResponsesStreamEvent event) {
			if (!"response.completed".equals(event.type()) && !"response.incomplete".equals(event.type())) {
				return false;
			}
			var response = event.response();
			if (response != null && response.output() != null) {
				List<ResponsesOutputItem> output = ResponseValues.RESPONSES.items(response.output(), "output item");
				for (int index = 0; index < output.size(); index++) {
					snapshot(index, output.get(index));
				}
			}
			return true;
		}

		private void snapshot(int outputIndex, ResponsesOutputItem item) {
			var messageContent = item.content();
			if ("message".equals(item.type()) && messageContent != null) {
				for (int index = 0; index < messageContent.size(); index++) {
					ResponsesContent part = ResponseValues.RESPONSES.required(messageContent.get(index),
							"message content");
					if ("refusal".equals(part.type())) {
						Map<Integer, StringBuilder> content = this.parts.computeIfAbsent(outputIndex,
								key -> new TreeMap<>());
						// Sparse snapshots must not erase an explanation already
						// received.
						String refusal = part.refusal();
						if (refusal != null) {
							content.put(index, new StringBuilder(refusal));
						}
						else {
							content.putIfAbsent(index, new StringBuilder());
						}
					}
				}
			}
		}

	}

}
