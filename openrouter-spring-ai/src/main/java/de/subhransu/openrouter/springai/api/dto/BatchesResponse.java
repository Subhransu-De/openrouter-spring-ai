package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of batches, with the newest first. Pass {@code lastId} as {@code after} to
 * read the next page.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record BatchesResponse(@Nullable List<BatchResponse> data, @JsonProperty("last_id") @Nullable String lastId,
		@JsonProperty("has_more") @Nullable Boolean hasMore) {
}
