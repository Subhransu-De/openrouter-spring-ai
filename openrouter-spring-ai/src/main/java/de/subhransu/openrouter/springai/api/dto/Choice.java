package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import de.subhransu.openrouter.springai.support.OptionSnapshots;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record Choice(@Nullable Integer index, @Nullable ChatMessage message, @Nullable Delta delta,
		@JsonProperty("finish_reason") @Nullable String finishReason,
		@JsonProperty("native_finish_reason") @Nullable Object nativeFinishReason, @Nullable ChoiceError error,
		@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	@Override
	public Map<String, @Nullable Object> extensions() {
		return Objects.requireNonNull(this.extensions);
	}

	public Choice {
		extensions = extensions == null ? Map.of() : OptionSnapshots.map(extensions);
	}

	public Choice(@Nullable Integer index, @Nullable ChatMessage message, @Nullable Delta delta,
			@Nullable String finishReason, @Nullable Object nativeFinishReason, @Nullable ChoiceError error) {
		this(index, message, delta, finishReason, nativeFinishReason, error, null);
	}

	public Choice(@Nullable Integer index, @Nullable ChatMessage message, @Nullable Delta delta,
			@Nullable String finishReason, @Nullable Object nativeFinishReason) {
		this(index, message, delta, finishReason, nativeFinishReason, null);
	}

}
