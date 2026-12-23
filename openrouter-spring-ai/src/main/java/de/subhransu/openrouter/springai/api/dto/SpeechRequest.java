package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

// Request body of POST /audio/speech. The success response is raw audio bytes. Delivery as a
// URL, separate tracks and timings make it JSON, and stream_format=sse makes it events.
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record SpeechRequest(String model, String input, @Nullable String voice,
		@JsonProperty("response_format") @Nullable String responseFormat, @Nullable Double speed,
		@Nullable String instructions, @Nullable ProviderPreferences provider, @Nullable String user,
		@JsonProperty("session_id") @Nullable String sessionId, @Nullable Map<String, @Nullable Object> trace,
		@JsonProperty("input_references") @Nullable List<ContentPart> inputReferences,
		@JsonProperty("output_delivery") @Nullable String outputDelivery,
		@JsonProperty("separate_tracks") @Nullable Boolean separateTracks,
		@JsonProperty("stream_format") @Nullable String streamFormat,
		@JsonProperty("timestamp_granularities") @Nullable List<String> timestampGranularities) {

}
