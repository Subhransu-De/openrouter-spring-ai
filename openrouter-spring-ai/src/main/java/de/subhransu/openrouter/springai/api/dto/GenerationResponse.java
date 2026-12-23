package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Response of {@code GET /generation}: what one earlier request used and cost.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record GenerationResponse(@Nullable Generation data) {

	/**
	 * One generation.
	 *
	 * @param id the generation id
	 * @param model the model that answered
	 * @param providerName the provider that answered
	 * @param totalCost the cost in USD
	 * @param tokensPrompt the prompt tokens
	 * @param tokensCompletion the completion tokens
	 * @param nativeTokensPrompt the prompt tokens that the provider reported
	 * @param nativeTokensCompletion the completion tokens that the provider reported
	 * @param finishReason why the generation ended
	 * @param extensions every other field by wire name, such as {@code latency}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Generation(@Nullable String id, @Nullable String model,
			@JsonProperty("provider_name") @Nullable String providerName,
			@JsonProperty("total_cost") @Nullable Double totalCost,
			@JsonProperty("tokens_prompt") @Nullable Integer tokensPrompt,
			@JsonProperty("tokens_completion") @Nullable Integer tokensCompletion,
			@JsonProperty("native_tokens_prompt") @Nullable Integer nativeTokensPrompt,
			@JsonProperty("native_tokens_completion") @Nullable Integer nativeTokensCompletion,
			@JsonProperty("finish_reason") @Nullable String finishReason,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}
}
