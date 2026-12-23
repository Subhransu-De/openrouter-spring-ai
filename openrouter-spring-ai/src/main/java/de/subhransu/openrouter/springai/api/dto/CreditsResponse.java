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
 * Response of {@code GET /credits}.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record CreditsResponse(@Nullable Credits data) {

	/**
	 * The credits of the account in USD: everything bought and everything used.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Credits(@JsonProperty("total_credits") @Nullable Double totalCredits,
			@JsonProperty("total_usage") @Nullable Double totalUsage,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}
}
