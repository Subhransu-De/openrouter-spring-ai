package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Map;
import org.jspecify.annotations.Nullable;

// Response of POST /decisions: one typed answer per question name. The extensions hold the
// other fields, such as truncated and state_text, which the spans of an answer refer to.
@JsonIgnoreProperties(ignoreUnknown = true)
public record DecisionsResponse(@Nullable String id, @Nullable String model, @Nullable String provider,
		@Nullable Map<String, @Nullable Answer> answers, @Nullable Usage usage,
		@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {

	/**
	 * One answer. {@code type} names which value is set: {@code noul}, {@code choice} or
	 * {@code score}; a {@code refusal} carries none, and the value of any other type is
	 * in {@code extensions}.
	 *
	 * @param type the answer type
	 * @param noul the probability of yes
	 * @param choice the selected option
	 * @param score the probability-weighted level
	 * @param probabilities the probability of each option, or of each level by index
	 * @param confidence the provider's confidence
	 * @param extensions every other field by wire name, such as {@code value} of an
	 * {@code extract_date} answer or {@code box}
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Answer(@Nullable String type, @Nullable Double noul, @Nullable String choice, @Nullable Double score,
			@Nullable Map<String, @Nullable Double> probabilities, @Nullable Double confidence,
			@JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
	}

}
