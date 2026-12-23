package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One event of a speech stream with {@code stream_format=sse}: a base64 audio chunk,
 * timings, the end of the audio, or an error.
 *
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record SpeechStreamEvent(@Nullable String type, @Nullable String audio,
		@Nullable List<SpeechResponse.Timing> words, @Nullable List<SpeechResponse.Timing> characters,
		@JsonProperty("media_type") @Nullable String mediaType, @Nullable Map<String, @Nullable Object> usage,
		@Nullable ResponseError error) {

	public static final String AUDIO_DELTA = "speech.audio.delta";

	public static final String TIMESTAMPS_DELTA = "speech.timestamps.delta";

	public static final String DONE = "speech.audio.done";

	public static final String ERROR = "error";

}
