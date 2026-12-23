package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Request body of {@code POST /rerank}.
 *
 * @param model the rerank model
 * @param query the query to rank the documents against
 * @param documents the documents, each a string or a {@link Document}
 * @param topN how many of the best documents to return, or {@code null} for all
 * @param provider the routing preferences
 * @param user an end-user identifier
 * @param sessionId groups related requests, at most 256 characters
 * @param trace observability metadata
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record RerankRequest(String model, String query, List<?> documents,
		@JsonProperty("top_n") @Nullable Integer topN, @Nullable ProviderPreferences provider, @Nullable String user,
		@JsonProperty("session_id") @Nullable String sessionId, @Nullable Map<String, @Nullable Object> trace) {

	public RerankRequest(String model, String query, List<?> documents, @Nullable Integer topN) {
		this(model, query, documents, topN, null, null, null, null);
	}

	/**
	 * A document with an image, as a URL or a data URL, for the models that read images.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Document(@Nullable String text, @Nullable String image) {
	}
}
