package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.api.dto.ResponsesContent;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCall;
import de.subhransu.openrouter.springai.api.dto.ResponsesOutputItem;
import de.subhransu.openrouter.springai.errors.OpenRouterDiagnosticSanitizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.part.MediaPart;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.TextPart;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Maps an assistant message of the history to Responses input items.
 *
 * <p>
 * One input item per part, in part order, as in Spring AI's
 * {@code OpenAiResponsesChatModel}. A part that carries the output item it was mapped
 * from replays that item verbatim, so reasoning keeps its encrypted content and its
 * position before the calls it led to. A text or tool call part whose value no longer
 * matches its item, because it was edited, replays that item with the new value, so its
 * id, phase and refusal stay; a part without an item is rebuilt, plain text in the easy
 * input shape. Reasoning without a Responses payload is skipped, since the API does not
 * accept reasoning another provider produced, and generated media is left out, as in
 * Spring AI's OpenAI model. A message stored by 0.3.0 replays its output snapshot.
 *
 * @author Subhransu De
 */
final class ResponsesAssistantReplay {

	private static final String MESSAGE_TYPE = "message";

	private final ObjectMapper objectMapper;

	ResponsesAssistantReplay(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	void map(Message message, List<Object> items) {
		boolean responsesParts = message instanceof AssistantMessage assistant && assistant.getParts()
			.stream()
			.anyMatch(part -> !StreamingParts.isPartial(part) && MessageParts.responsesItem(part) != null);
		if (!responsesParts && replaySnapshot(message, items)) {
			return;
		}
		// A Responses message item carries its own refusal. The metadata holds it when it
		// came from another mode, or when the item that carried it was replaced.
		String refusal = message.getMetadata().get(RefusalMetadata.REFUSAL) instanceof String text
				&& !(responsesParts && carriesRefusal((AssistantMessage) message)) ? text : null;
		if (message instanceof AssistantMessage assistant) {
			replayParts(assistant, refusal, items);
		}
		else if (StringUtils.hasLength(message.getText()) || refusal != null) {
			items.add(messageItem(message.getText(), refusal));
		}
	}

	private boolean carriesRefusal(AssistantMessage message) {
		List<ResponsesOutputItem> stored = message.getParts()
			.stream()
			.filter(part -> !StreamingParts.isPartial(part))
			.map(MessageParts::responsesItem)
			.filter(Objects::nonNull)
			.map(this::readItem)
			.toList();
		return RefusalMetadata.responses(stored) != null;
	}

	/**
	 * A message without complete Responses parts, such as one stored by 0.3.0 or a single
	 * stream chunk, replays its legacy output snapshot when it has reasoning.
	 */
	private boolean replaySnapshot(Message message, List<Object> items) {
		Object reasoning = message.getMetadata().get(ReasoningMetadata.RESPONSES_ITEMS);
		if (!(reasoning instanceof List<?> reasoningItems) || reasoningItems.isEmpty()) {
			return false;
		}
		Object output = message.getMetadata().get(ReasoningMetadata.RESPONSES_OUTPUT_ITEMS);
		if (output instanceof List<?> outputItems && !outputItems.isEmpty()) {
			validateSnapshot(message, outputItems);
			// Reasoning must retain its position relative to messages and calls.
			// Rebuilding these separately changes the provider's continuation.
			items.addAll(outputItems);
			return true;
		}
		throw new IllegalArgumentException("RESPONSES cannot replay reasoning without an output snapshot; "
				+ "retain the original assistant message or start a new conversation without its reasoning state");
	}

	private void replayParts(AssistantMessage message, @Nullable String refusal, List<Object> items) {
		// A refusal goes with the first text, or first when there is none.
		String pendingRefusal = refusal;
		if (pendingRefusal != null && message.getParts()
			.stream()
			.noneMatch(part -> part instanceof TextPart && !StreamingParts.isPartial(part))) {
			items.add(messageItem(null, pendingRefusal));
			pendingRefusal = null;
		}
		for (MessagePart part : message.getParts()) {
			if (StreamingParts.isPartial(part)) {
				continue;
			}
			switch (part) {
				case TextPart text -> {
					if (replayText(text, pendingRefusal, items)) {
						pendingRefusal = null;
					}
				}
				case ToolCallPart toolCall -> replayToolCall(toolCall, items);
				case MediaPart ignored -> {
				}
				default -> {
					String item = MessageParts.responsesItem(part);
					if (item != null) {
						items.add(this.objectMapper.readTree(item));
					}
				}
			}
		}
	}

	/** Returns whether the refusal was sent with this text. */
	private boolean replayText(TextPart text, @Nullable String refusal, List<Object> items) {
		String item = MessageParts.responsesItem(text);
		if (item != null) {
			if (text.text().equals(OpenRouterResponsesResponseMapper.text(List.of(readItem(item))))) {
				items.add(this.objectMapper.readTree(item));
			}
			else {
				editedMessage((ObjectNode) this.objectMapper.readTree(item), text.text(), items);
			}
			return false;
		}
		if (refusal != null) {
			items.add(messageItem(text.text(), refusal));
			return true;
		}
		if (StringUtils.hasLength(text.text())) {
			// Plain assistant history takes the easy input shape, as in Spring AI.
			Map<String, Object> message = new LinkedHashMap<>();
			message.put("type", MESSAGE_TYPE);
			message.put("role", "assistant");
			message.put("content", text.text());
			items.add(message);
		}
		return false;
	}

	/**
	 * The original message item with its text replaced, so its id, phase and refusal
	 * stay. The annotations of the old text are dropped with it.
	 */
	private static void editedMessage(ObjectNode message, String text, List<Object> items) {
		ArrayNode content = message.arrayNode();
		if (StringUtils.hasLength(text)) {
			content.addObject().put("type", "output_text").put("text", text).putArray("annotations");
		}
		JsonNode original = message.get("content");
		if (original != null) {
			for (JsonNode entry : original) {
				if ("refusal".equals(entry.path("type").asString())) {
					content.add(entry);
				}
			}
		}
		if (!content.isEmpty()) {
			message.set("content", content);
			items.add(message);
		}
	}

	private void replayToolCall(ToolCallPart toolCall, List<Object> items) {
		AssistantMessage.ToolCall call = toolCall.toolCall();
		String item = MessageParts.responsesItem(toolCall);
		if (item == null) {
			items.add(new ResponsesFunctionCall("function_call", call.id(), call.name(), call.arguments()));
		}
		else if (call.equals(OpenRouterResponsesResponseMapper.toolCall(readItem(item)))) {
			items.add(this.objectMapper.readTree(item));
		}
		else {
			// The original item with the edited call, so its id and status stay.
			ObjectNode edited = (ObjectNode) this.objectMapper.readTree(item);
			edited.put("call_id", call.id()).put("name", call.name()).put("arguments", call.arguments());
			items.add(edited);
		}
	}

	private ResponsesOutputItem readItem(String item) {
		return this.objectMapper.readValue(item, ResponsesOutputItem.class);
	}

	private static ResponsesOutputItem messageItem(@Nullable String text, @Nullable String refusal) {
		List<@Nullable ResponsesContent> content = new ArrayList<>();
		if (StringUtils.hasLength(text)) {
			content.add(new ResponsesContent("output_text", text));
		}
		if (refusal != null) {
			content.add(new ResponsesContent("refusal", null, null, refusal));
		}
		return new ResponsesOutputItem(null, MESSAGE_TYPE, "completed", "assistant", content);
	}

	private void validateSnapshot(Message message, List<?> outputItems) {
		// Validate the serialized shape, including raw items and deserialized metadata.
		List<ResponsesOutputItem> snapshot = Arrays
			.asList(this.objectMapper.convertValue(outputItems, ResponsesOutputItem[].class));
		if (!GeneratedImageMapper.responsesMedia(snapshot).isEmpty()) {
			throw new IllegalArgumentException(
					"RESPONSES does not support assistant media history in output snapshots; "
							+ "start a new conversation without its reasoning state");
		}
		List<AssistantMessage.ToolCall> calls = message instanceof AssistantMessage assistant ? assistant.getToolCalls()
				: List.of();
		if (!Objects.equals(OpenRouterResponsesResponseMapper.text(snapshot),
				message.getText() != null ? message.getText() : "")
				|| !Objects.equals(OpenRouterResponsesResponseMapper.toolCalls(null, null, snapshot,
						OpenRouterDiagnosticSanitizer.keyless()), calls)
				|| !Objects.equals(RefusalMetadata.responses(snapshot),
						message.getMetadata().get(RefusalMetadata.REFUSAL))) {
			throw new IllegalArgumentException("RESPONSES cannot replay a stale assistant output snapshot: "
					+ "text, tool calls, or refusal metadata changed; retain the original assistant message "
					+ "or start a new conversation without its reasoning state");
		}
	}

}
