package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Response of {@code POST /rerank}, with the best document first.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record RerankResponse(@Nullable String id, @Nullable String model, @Nullable String provider,
		@Nullable List<Result> results, @Nullable Usage usage) {

	/**
	 * One ranked document.
	 *
	 * @param index the position of the document in the request
	 * @param relevanceScore how well it matches the query; higher is better
	 * @param document the document
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Result(@Nullable Integer index, @JsonProperty("relevance_score") @Nullable Double relevanceScore,
			RerankRequest.@Nullable Document document) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Usage(@Nullable Double cost, @JsonProperty("search_units") @Nullable Integer searchUnits,
			@JsonProperty("total_tokens") @Nullable Integer totalTokens) {
	}
}
