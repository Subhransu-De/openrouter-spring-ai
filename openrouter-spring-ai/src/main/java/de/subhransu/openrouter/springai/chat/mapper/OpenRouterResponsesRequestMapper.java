package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.support.OptionChecks;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import de.subhransu.openrouter.springai.api.dto.ProviderPreferences;
import de.subhransu.openrouter.springai.api.dto.ReasoningOptions;
import de.subhransu.openrouter.springai.api.dto.ResponsesContent;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCallOutput;
import de.subhransu.openrouter.springai.api.dto.ResponsesInputMessage;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesTool;
import de.subhransu.openrouter.springai.chat.OpenRouterChatOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterCacheBreakpoint;
import de.subhransu.openrouter.springai.chat.OpenRouterProviderPreferences;
import de.subhransu.openrouter.springai.chat.OpenRouterReasoningOptions;
import de.subhransu.openrouter.springai.chat.OpenRouterServerTool;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.node.ObjectNode;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.part.MediaPart;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.TextPart;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

public final class OpenRouterResponsesRequestMapper {

	private static final Log logger = LogFactory.getLog(OpenRouterResponsesRequestMapper.class);

	private static final String MESSAGE_TYPE = "message";

	private final ObjectMapper objectMapper;

	private final ResponsesAssistantReplay assistantReplay;

	public OpenRouterResponsesRequestMapper(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
		this.assistantReplay = new ResponsesAssistantReplay(objectMapper);
	}

	public ResponsesRequest map(List<Message> messages, OpenRouterChatOptions options, boolean stream,
			List<ToolDefinition> toolDefinitions) {
		AudioOutputMapper.validateRequest(messages, options, stream, true);
		for (Message message : messages) {
			if (message.getMetadata().containsKey(OpenRouterCacheBreakpoint.METADATA_KEY)) {
				throw new IllegalArgumentException(
						"RESPONSES does not support cache_control breakpoints; use CHAT_COMPLETIONS");
			}
		}
		rejectUnsupported("seed", options.getSeed());
		rejectUnsupported("repetitionPenalty", options.getRepetitionPenalty());
		rejectUnsupported("minP", options.getMinP());
		rejectUnsupported("topA", options.getTopA());
		rejectUnsupported("includeUsage", options.getIncludeUsage());
		rejectUnsupported("logprobs", options.getLogprobs());
		rejectUnsupported("logitBias", options.getLogitBias());
		rejectUnsupported("prediction", options.getPrediction());
		List<OpenRouterServerTool> serverTools = Objects.requireNonNullElse(options.getServerTools(), List.of());
		var serviceTier = options.getServiceTier();
		return ResponsesRequest.builder()
			.model(options.getModel())
			.models(options.getModels())
			.input(mapInput(messages))
			.instructions(mapInstructions(messages))
			.maxOutputTokens(maxOutputTokens(options))
			.stream(stream)
			.temperature(options.getTemperature())
			.topP(options.getTopP())
			.topK(options.getTopK())
			.frequencyPenalty(options.getFrequencyPenalty())
			.presencePenalty(options.getPresencePenalty())
			.stop(options.getStopSequences())
			.metadata(options.getMetadata())
			.provider(mapProvider(options.getProvider(), options.getProviderExtraBody()))
			.reasoning(mapReasoning(options.getReasoning()))
			.route(options.getRoute())
			.serviceTier(serviceTier != null ? serviceTier.value() : null)
			.user(options.getUser())
			.sessionId(options.getSessionId())
			.trace(TraceMapper.map(options.getTrace()))
			.parallelToolCalls(options.getParallelToolCalls())
			.toolChoice(ToolChoiceMapper.map(options.getToolChoice(), true, this.objectMapper, toolDefinitions,
					serverTools))
			.tools(mapTools(toolDefinitions, options.getToolStrict(), serverTools))
			.modalities(options.getModalities())
			.imageConfig(options.getImageConfig())
			.text(mapText(options))
			.topLogprobs(options.getTopLogprobs())
			.promptCacheKey(options.getPromptCacheKey())
			.promptCacheOptions(PromptCacheMapper.map(options.getPromptCacheOptions()))
			.extraBody(options.getExtraBody())
			.build();
	}

	// Rejecting both limits would break a default maxCompletionTokens with a request
	// maxTokens, because options merge field by field. maxCompletionTokens wins, as in
	// Spring AI's OpenAI options.
	private static @Nullable Integer maxOutputTokens(OpenRouterChatOptions options) {
		Integer maxCompletionTokens = options.getMaxCompletionTokens();
		Integer maxTokens = options.getMaxTokens();
		if (maxCompletionTokens != null && maxTokens != null && !maxCompletionTokens.equals(maxTokens)) {
			OptionChecks.warnOnce(logger, "responses-max-output-tokens-" + maxCompletionTokens + "-" + maxTokens,
					() -> "RESPONSES sends one output limit as max_output_tokens: using maxCompletionTokens "
							+ maxCompletionTokens + " and ignoring maxTokens " + maxTokens
							+ ". Set only one of them in this mode.");
		}
		return maxCompletionTokens != null ? maxCompletionTokens : maxTokens;
	}

	private static void rejectUnsupported(String name, @Nullable Object value) {
		if (value != null) {
			throw new IllegalArgumentException(
					"RESPONSES does not support " + name + "; unset it or use CHAT_COMPLETIONS");
		}
	}

	private @Nullable Map<String, @Nullable Object> mapText(OpenRouterChatOptions options) {
		// Responses takes the output format and the verbosity inside text.
		Map<String, @Nullable Object> text = new LinkedHashMap<>();
		ObjectNode format = new OutputFormatMapper(this.objectMapper).map(options);
		if (format != null && format.has("json_schema")) {
			ObjectNode schema = (ObjectNode) format.remove("json_schema");
			schema.put("type", "json_schema");
			format = schema;
		}
		if (format != null) {
			String type = format.path("type").stringValue();
			if ("grammar".equals(type) || "python".equals(type)) {
				rejectUnsupported("responseFormat " + type, format);
			}
			text.put("format", format);
		}
		if (options.getVerbosity() != null) {
			text.put("verbosity", options.getVerbosity());
		}
		return text.isEmpty() ? null : text;
	}

	private @Nullable List<ResponsesTool> mapTools(List<ToolDefinition> toolDefinitions, @Nullable Boolean strict,
			List<OpenRouterServerTool> serverTools) {
		List<ResponsesTool> tools = new ArrayList<>();
		for (ToolDefinition toolDefinition : toolDefinitions) {
			tools.add(new ResponsesTool("function", toolDefinition.name(), toolDefinition.description(),
					ToolSchemaValidator.read(this.objectMapper, toolDefinition, strict), strict));
		}
		for (OpenRouterServerTool serverTool : serverTools) {
			JsonNode parameters = serverTool.parameters() != null
					? this.objectMapper.valueToTree(serverTool.parameters()) : null;
			tools.add(new ResponsesTool(serverTool.type(), null, null, parameters));
		}
		return tools.isEmpty() ? null : tools;
	}

	private @Nullable String mapInstructions(List<Message> messages) {
		List<String> systemMessages = messages.stream()
			.filter(message -> message.getMessageType() == MessageType.SYSTEM)
			.map(Message::getText)
			.filter(StringUtils::hasText)
			.toList();
		return systemMessages.isEmpty() ? null : String.join("\n", systemMessages);
	}

	private List<Object> mapInput(List<Message> messages) {
		List<Object> mapped = new ArrayList<>(messages.size());
		for (Message message : messages) {
			if (message.getMessageType() == MessageType.SYSTEM) {
				continue;
			}
			if (message instanceof ToolResponseMessage toolResponseMessage) {
				for (ToolResponseMessage.ToolResponse response : toolResponseMessage.getResponses()) {
					// OpenRouter requires an id on function_call_output items in
					// conversation history;
					// it is caller-generated, so derive a stable one from the call id.
					mapped.add(new ResponsesFunctionCallOutput("fc_output_" + response.id(), "function_call_output",
							response.id(), response.responseData()));
				}
				continue;
			}
			mapMessage(message, mapped);
		}
		return mapped;
	}

	private void mapMessage(Message message, List<Object> items) {
		if (message.getMessageType() == MessageType.ASSISTANT) {
			this.assistantReplay.map(message, items);
		}
		else {
			items.add(inputMessage(mapRole(message.getMessageType()), message));
		}
	}

	private ResponsesInputMessage inputMessage(String role, Message message) {
		if (!(message instanceof UserMessage userMessage) || CollectionUtils.isEmpty(userMessage.getMedia())) {
			return new ResponsesInputMessage(MESSAGE_TYPE, role,
					List.of(new ResponsesContent("input_text", message.getText())));
		}
		// Text and media keep their order in the message.
		List<ResponsesContent> content = new ArrayList<>();
		for (MessagePart part : userMessage.getParts()) {
			if (part instanceof TextPart text && StringUtils.hasLength(text.text())) {
				content.add(new ResponsesContent("input_text", text.text()));
			}
			else if (part instanceof MediaPart media) {
				content.add(MediaContentMapper.responses(media.media()));
			}
		}
		return new ResponsesInputMessage(MESSAGE_TYPE, role, content);
	}

	private String mapRole(MessageType messageType) {
		return switch (messageType) {
			case ASSISTANT -> "assistant";
			case USER, TOOL -> "user";
			case SYSTEM -> throw new IllegalArgumentException("System messages map to instructions");
		};
	}

	private @Nullable ProviderPreferences mapProvider(@Nullable OpenRouterProviderPreferences provider,
			@Nullable Map<String, @Nullable Object> extraBody) {
		if (provider == null) {
			return extraBody == null || extraBody.isEmpty() ? null
					: new ProviderPreferences(null, null, null, null, null, null, null, extraBody);
		}
		return new ProviderPreferences(provider.allowFallbacks(), provider.requireParameters(),
				provider.dataCollection(), provider.order(), provider.ignore(), provider.quantizations(),
				provider.sort(), extraBody);
	}

	private @Nullable ReasoningOptions mapReasoning(@Nullable OpenRouterReasoningOptions reasoning) {
		if (reasoning == null) {
			return null;
		}
		return new ReasoningOptions(reasoning.effort(), reasoning.maxTokens(), reasoning.exclude(), reasoning.enabled(),
				reasoning.summary(), reasoning.mode(), reasoning.context());
	}

}
