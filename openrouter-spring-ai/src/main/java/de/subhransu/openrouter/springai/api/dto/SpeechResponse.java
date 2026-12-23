package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The JSON answer of {@code POST /audio/speech}: the audio as base64 or as a signed URL,
 * with timings when the request asked for them, or one entry per separated track.
 *
 * @param audio the base64-encoded audio, when there is no {@code url}
 * @param mediaType the media type of the audio
 * @param url a signed download URL, which anyone who has it can use until it expires
 * @param expiresAt when the URL expires, in Unix seconds
 * @param words the word timings
 * @param characters the character timings
 * @param tracks the separated tracks
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record SpeechResponse(@Nullable String audio, @JsonProperty("media_type") @Nullable String mediaType,
		@Nullable String url, @JsonProperty("expires_at") @Nullable Long expiresAt, @Nullable List<Timing> words,
		@Nullable List<Timing> characters, @Nullable List<Track> tracks) {

	/**
	 * When a word or character is spoken, in seconds from the start of the audio.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Timing(@Nullable String text, @Nullable Double start, @Nullable Double end) {
	}

	/**
	 * One separated track. The type is speaker, sfx, bgm or composite.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	@JsonInclude(Include.NON_NULL)
	public record Track(@Nullable String type, @Nullable String description, @Nullable String audio,
			@JsonProperty("media_type") @Nullable String mediaType, @Nullable String url,
			@JsonProperty("expires_at") @Nullable Long expiresAt) {
	}
}
