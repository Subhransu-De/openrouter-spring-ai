package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

// One page of batch results. Pass nextCursor as cursor to read the next page.
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record BatchResultsResponse(@Nullable List<BatchResponse.Result> data,
		@JsonProperty("has_more") @Nullable Boolean hasMore, @JsonProperty("next_cursor") @Nullable String nextCursor) {
}
