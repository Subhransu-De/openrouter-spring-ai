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
 * Response of {@code GET /key}: the limits and the usage of the API key that asks.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record KeyResponse(@Nullable Key data) {

	/**
	 * One API key.
	 *
	 * @param label the readable label of the key
	 * @param limit the spending limit in USD, or {@code null} for none
	 * @param limitRemaining what is left of the limit
	 * @param usage the spending so far
	 * @param isFreeTier whether this is a free tier key
	 * @param extensions every other field by wire name, such as {@code usage_daily}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Key(@Nullable String label, @Nullable Double limit,
			@JsonProperty("limit_remaining") @Nullable Double limitRemaining, @Nullable Double usage,
			@JsonProperty("is_free_tier") @Nullable Boolean isFreeTier,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}
}
