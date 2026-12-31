package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import org.jspecify.annotations.Nullable;

// JSON request body of POST /decisions. The state is a string, a JSON object or
// an array of strings and content parts.
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record DecisionsRequest(String model, Object state, Map<String, Question> questions,
		@Nullable ProviderPreferences provider, @Nullable String user,
		@JsonProperty("session_id") @Nullable String sessionId, @Nullable Map<String, @Nullable Object> trace,
		@Nullable Map<String, ImageAsset> assets, @JsonProperty("reference_date") @Nullable String referenceDate) {

	/**
	 * One typed question, such as a {@code noul}, {@code choice}, {@code score} or
	 * {@code extract_date}.
	 *
	 * @param type the question type
	 * @param instructions what the model decides
	 * @param criteria the {@code true}/{@code false} descriptions of a {@code noul}, the
	 * options of a {@code choice}, the ordered levels of a {@code score} or the settings
	 * of an {@code extract_*} question
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Question(String type, String instructions, @Nullable Object criteria) {
	}

	/**
	 * An image that the state, the instructions or the criteria refer to by its key in
	 * {@code assets}. Every asset must be referenced.
	 *
	 * @param format {@code png} or {@code jpeg}
	 * @param dataBase64 the file in base64, without a {@code data:} prefix
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ImageAsset(String format, @JsonProperty("data_base64") String dataBase64) {
	}

}
