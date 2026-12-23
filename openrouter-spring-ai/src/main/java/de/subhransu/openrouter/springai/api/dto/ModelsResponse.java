package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A list of models, from {@code GET /models} or the catalogue of one endpoint.
 *
 * @param data the models
 * @param totalCount how many models match, when the endpoint pages its answer
 * @param extensions every other field by wire name, such as {@code links} to the next
 * page
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record ModelsResponse(@Nullable List<Model> data, @JsonProperty("total_count") @Nullable Integer totalCount,
		@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {

	/**
	 * One model.
	 *
	 * @param id the model id to send in requests
	 * @param name the display name
	 * @param description the description
	 * @param created when OpenRouter added the model, in Unix seconds
	 * @param contextLength the context window in tokens
	 * @param architecture the input and output modalities and the tokenizer
	 * @param pricing the prices in USD per token or unit, as decimal strings
	 * @param extensions every other field by wire name, such as
	 * {@code supported_parameters}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Model(@Nullable String id, @Nullable String name, @Nullable String description,
			@Nullable Long created, @JsonProperty("context_length") @Nullable Integer contextLength,
			@Nullable Map<String, @Nullable Object> architecture, @Nullable Map<String, @Nullable Object> pricing,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}
}
