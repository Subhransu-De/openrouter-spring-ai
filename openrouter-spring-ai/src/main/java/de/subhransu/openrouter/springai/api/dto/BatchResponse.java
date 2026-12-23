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
 * A batch and its progress.
 *
 * @param id the batch id
 * @param endpoint the endpoint that the requests go to
 * @param model the model of the requests
 * @param status the status, such as {@code validating}, {@code in_progress} or
 * {@code completed}
 * @param requestCounts how many requests there are, have completed and have failed
 * @param usage the usage and cost of the finished requests
 * @param results the results of a finished batch; read a large batch page by page
 * @param error why the batch failed
 * @param extensions every other field by wire name, such as {@code created_at}
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record BatchResponse(@Nullable String id, @Nullable String endpoint, @Nullable String model,
		@Nullable String status, @JsonProperty("request_counts") @Nullable Counts requestCounts, @Nullable Usage usage,
		@Nullable List<Result> results, @Nullable Map<String, @Nullable Object> error,
		@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Counts(@Nullable Integer total, @Nullable Integer completed, @Nullable Integer failed) {
	}

	/**
	 * The result of one request: a response or an error.
	 *
	 * @param id the id of the result
	 * @param customId the id that the request had
	 * @param response the response; its {@code body} is what the endpoint answered
	 * @param error why the request failed
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Result(@Nullable String id, @JsonProperty("custom_id") @Nullable String customId,
			@Nullable Map<String, @Nullable Object> response, @Nullable Map<String, @Nullable Object> error) {
	}
}
