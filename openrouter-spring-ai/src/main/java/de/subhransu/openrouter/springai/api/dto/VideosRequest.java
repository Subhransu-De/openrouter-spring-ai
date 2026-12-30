package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import de.subhransu.openrouter.springai.support.OptionSnapshots;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

/**
 * Request body of {@code POST /videos}. Most fields depend on the model, so they are a
 * map; {@code GET /videos/models} lists what each model takes.
 *
 * @param model the video model
 * @param prompt what the video shows; some models need only an input image
 * @param parameters every other field by wire name, such as {@code duration},
 * {@code resolution} or {@code input_references}
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record VideosRequest(String model, @Nullable String prompt,
		@JsonAnyGetter @Nullable Map<String, @Nullable Object> parameters) {

	public VideosRequest {
		parameters = OptionSnapshots.map(parameters);
		Assert.isTrue(parameters == null || !parameters.containsKey("model") && !parameters.containsKey("prompt"),
				"parameters must not set model or prompt; use the record components");
	}
}
