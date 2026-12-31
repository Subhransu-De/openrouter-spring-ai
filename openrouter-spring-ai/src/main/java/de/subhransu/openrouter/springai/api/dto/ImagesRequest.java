package de.subhransu.openrouter.springai.api.dto;

import org.jspecify.annotations.Nullable;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record ImagesRequest(String model, String prompt, @Nullable Integer n, @Nullable String size,
		@Nullable String resolution, @JsonProperty("aspect_ratio") @Nullable String aspectRatio,
		@Nullable String quality, @JsonProperty("output_format") @Nullable String outputFormat,
		@Nullable String background, @JsonProperty("output_compression") @Nullable Integer outputCompression,
		@Nullable Integer seed, @Nullable Boolean stream,
		@JsonProperty("input_references") @Nullable List<ContentPart> inputReferences,
		@Nullable Map<String, @Nullable Object> provider, @JsonProperty("session_id") @Nullable String sessionId,
		@Nullable Map<String, @Nullable Object> trace, @JsonProperty("response_format") @Nullable String responseFormat,
		@Nullable String user, @Nullable ContentPart markup,
		@JsonProperty("image_edit_details") @Nullable List<Map<String, @Nullable Object>> imageEditDetails,
		@JsonProperty("frame_count") @Nullable Integer frameCount,
		@JsonProperty("frame_duration_ms") @Nullable Integer frameDurationMs) {

	/**
	 * Creates a request without {@code session_id}, {@code trace} and the fields after
	 * them.
	 */
	public ImagesRequest(String model, String prompt, @Nullable Integer n, @Nullable String size,
			@Nullable String resolution, @Nullable String aspectRatio, @Nullable String quality,
			@Nullable String outputFormat, @Nullable String background, @Nullable Integer outputCompression,
			@Nullable Integer seed, @Nullable Boolean stream, @Nullable List<ContentPart> inputReferences,
			@Nullable Map<String, @Nullable Object> provider) {
		this(model, prompt, n, size, resolution, aspectRatio, quality, outputFormat, background, outputCompression,
				seed, stream, inputReferences, provider, null, null, null, null, null, null, null, null);
	}

}
