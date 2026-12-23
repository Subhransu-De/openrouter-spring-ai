package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Request body of {@code POST /batches}. OpenRouter requires {@code requests} to be the
 * last field.
 *
 * @param endpoint the endpoint that every request goes to, such as
 * {@code /v1/chat/completions}
 * @param model the model of every request
 * @param provider the routing preferences, {@code only} and {@code allow_fallbacks}
 * @param callbackUrl an HTTPS URL that is called when the batch ends
 * @param requests the requests
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
@JsonPropertyOrder({ "endpoint", "model", "provider", "callback_url", "requests" })
public record BatchRequest(String endpoint, String model, @Nullable ProviderPreferences provider,
		@JsonProperty("callback_url") @Nullable String callbackUrl, List<Item> requests) {

	/**
	 * One request of a batch.
	 *
	 * @param customId your id for the request, which its result repeats
	 * @param body the request, such as a {@link ChatCompletionRequest}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Item(@JsonProperty("custom_id") String customId, Object body) {
	}
}
