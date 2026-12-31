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
public record ImagesStreamEvent(@Nullable String type,
		@JsonProperty("partial_image_index") @Nullable Integer partialImageIndex,
		@JsonProperty("b64_json") @Nullable String b64Json, @JsonProperty("media_type") @Nullable String mediaType,
		@Nullable Long created, @Nullable Usage usage, @Nullable ResponseError error, @Nullable String url,
		@JsonProperty("image_edit_details") @Nullable List<Map<String, @Nullable Object>> imageEditDetails) {

	public ImagesStreamEvent(@Nullable String type, @Nullable Integer partialImageIndex, @Nullable String b64Json,
			@Nullable String mediaType, @Nullable Long created, @Nullable Usage usage, @Nullable ResponseError error) {
		this(type, partialImageIndex, b64Json, mediaType, created, usage, error, null, null);
	}

	public static final String PARTIAL_IMAGE = "image_generation.partial_image";

	public static final String COMPLETED = "image_generation.completed";

	public static final String ERROR = "error";

}
