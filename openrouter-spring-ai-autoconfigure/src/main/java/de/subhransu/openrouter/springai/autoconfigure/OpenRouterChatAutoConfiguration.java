package de.subhransu.openrouter.springai.autoconfigure;

import tools.jackson.databind.json.JsonMapper;
import de.subhransu.openrouter.springai.OpenRouterIdentifiers;
import de.subhransu.openrouter.springai.api.OpenRouterApi;
import de.subhransu.openrouter.springai.chat.OpenRouterChatModel;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.observation.ChatModelObservationConvention;
import org.springframework.ai.model.SpringAIModelProperties;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryAutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.unit.DataSize;

@AutoConfiguration(after = { OpenRouterApiAutoConfiguration.class, SpringAiRetryAutoConfiguration.class },
		afterName = "org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration")
@ConditionalOnClass({ OpenRouterChatModel.class, ChatModel.class })
@ConditionalOnBean(OpenRouterApi.class)
@ConditionalOnProperty(name = SpringAIModelProperties.CHAT_MODEL, havingValue = OpenRouterIdentifiers.PROVIDER_ID,
		matchIfMissing = true)
@EnableConfigurationProperties(OpenRouterChatProperties.class)
public final class OpenRouterChatAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean(ChatModel.class)
	OpenRouterChatModel openRouterChatModel(OpenRouterApi openRouterApi, OpenRouterChatProperties chatProperties,
			ObjectProvider<ToolCallingManager> toolCallingManagerProvider,
			ObjectProvider<RetryTemplate> retryTemplateProvider, ObjectProvider<JsonMapper> jsonMapperProvider,
			ObjectProvider<ObservationRegistry> observationRegistryProvider,
			ObjectProvider<ChatModelObservationConvention> observationConventionProvider) {
		OpenRouterChatModel.Builder chatModelBuilder = OpenRouterChatModel.builder()
			.openRouterApi(openRouterApi)
			.options(chatProperties.toOptions())
			.toolCallingManager(toolCallingManagerProvider.getIfAvailable())
			.retryTemplate(retryTemplateProvider.getIfUnique())
			.objectMapper(jsonMapperProvider.getIfUnique(JsonMapper::new))
			.observationRegistry(observationRegistryProvider.getIfUnique())
			.streamingStateMaxBytes(chatProperties.getStreamingState().getMaxSize().toBytes())
			.streamingStateMaxChoices(chatProperties.getStreamingState().getMaxChoices())
			.toolCallAggregationMaxBytes(chatProperties.getToolCallAggregation().getMaxSize().toBytes())
			.toolCallAggregationMaxChunks(chatProperties.getToolCallAggregation().getMaxChunks())
			.toolCallAggregationMaxDuration(chatProperties.getToolCallAggregation().getMaxDuration());
		OpenRouterChatProperties.ResponsesStream responsesStream = chatProperties.getResponsesStream();
		DataSize responsesMaxSize = responsesStream.getMaxSize();
		if (responsesMaxSize != null) {
			chatModelBuilder.responsesStreamMaxBytes(responsesMaxSize.toBytes());
		}
		Integer responsesMaxChunks = responsesStream.getMaxChunks();
		if (responsesMaxChunks != null) {
			chatModelBuilder.responsesStreamMaxChunks(responsesMaxChunks);
		}
		Duration responsesMaxDuration = responsesStream.getMaxDuration();
		if (responsesMaxDuration != null) {
			chatModelBuilder.responsesStreamMaxDuration(responsesMaxDuration);
		}
		OpenRouterChatModel chatModel = chatModelBuilder.build();
		observationConventionProvider.ifAvailable(chatModel::setObservationConvention);
		return chatModel;
	}

}
