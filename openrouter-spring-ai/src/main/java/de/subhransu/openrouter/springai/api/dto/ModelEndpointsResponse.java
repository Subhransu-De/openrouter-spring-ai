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
 * Response of {@code GET /models/{author}/{slug}/endpoints}: the providers that serve a
 * model.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record ModelEndpointsResponse(@Nullable Data data) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Data(@Nullable String id, @Nullable String name, @Nullable List<Endpoint> endpoints,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}

	/**
	 * One provider's endpoint.
	 *
	 * @param providerName the display name of the provider
	 * @param tag the slug to use in provider routing
	 * @param contextLength the context window in tokens
	 * @param pricing the prices in USD per token or unit, as decimal strings
	 * @param quantization the quantization level
	 * @param extensions every other field by wire name, such as {@code uptime_last_30m}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Endpoint(@JsonProperty("provider_name") @Nullable String providerName, @Nullable String tag,
			@JsonProperty("context_length") @Nullable Integer contextLength,
			@Nullable Map<String, @Nullable Object> pricing, @Nullable String quantization,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}
}
