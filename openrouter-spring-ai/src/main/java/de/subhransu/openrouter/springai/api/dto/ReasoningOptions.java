package de.subhransu.openrouter.springai.api.dto;

import org.jspecify.annotations.Nullable;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record ReasoningOptions(@Nullable String effort, @JsonProperty("max_tokens") @Nullable Integer maxTokens,
		@Nullable Boolean exclude, @Nullable Boolean enabled, @Nullable String summary, @Nullable String mode,
		@Nullable String context) {
}
