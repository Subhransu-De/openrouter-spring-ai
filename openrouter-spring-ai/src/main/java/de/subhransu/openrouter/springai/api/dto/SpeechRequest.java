package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

	/**
	 * Returns a builder for this request. Prefer it over the canonical constructor, whose
	 * parameter list grows whenever OpenRouter adds a request field.
	 */
	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {

		private @Nullable String model;

		private @Nullable String input;

		private @Nullable String voice;

		private @Nullable String responseFormat;

		private @Nullable Double speed;

		private @Nullable String instructions;

		private @Nullable ProviderPreferences provider;

		private @Nullable String user;

		private @Nullable String sessionId;

		private @Nullable Map<String, @Nullable Object> trace;

		private @Nullable List<ContentPart> inputReferences;

		private @Nullable String outputDelivery;

		private @Nullable Boolean separateTracks;

		private @Nullable String streamFormat;

		private @Nullable List<String> timestampGranularities;

		private Builder() {
		}

		public Builder model(String model) {
			this.model = model;
			return this;
		}

		public Builder input(String input) {
			this.input = input;
			return this;
		}

		public Builder voice(@Nullable String voice) {
			this.voice = voice;
			return this;
		}

		public Builder responseFormat(@Nullable String responseFormat) {
			this.responseFormat = responseFormat;
			return this;
		}

		public Builder speed(@Nullable Double speed) {
			this.speed = speed;
			return this;
		}

		public Builder instructions(@Nullable String instructions) {
			this.instructions = instructions;
			return this;
		}

		public Builder provider(@Nullable ProviderPreferences provider) {
			this.provider = provider;
			return this;
		}

		public Builder user(@Nullable String user) {
			this.user = user;
			return this;
		}

		public Builder sessionId(@Nullable String sessionId) {
			this.sessionId = sessionId;
			return this;
		}

		public Builder trace(@Nullable Map<String, @Nullable Object> trace) {
			this.trace = trace;
			return this;
		}

		public Builder inputReferences(@Nullable List<ContentPart> inputReferences) {
			this.inputReferences = inputReferences;
			return this;
		}

		public Builder outputDelivery(@Nullable String outputDelivery) {
			this.outputDelivery = outputDelivery;
			return this;
		}

		public Builder separateTracks(@Nullable Boolean separateTracks) {
			this.separateTracks = separateTracks;
			return this;
		}

		public Builder streamFormat(@Nullable String streamFormat) {
			this.streamFormat = streamFormat;
			return this;
		}

		public Builder timestampGranularities(@Nullable List<String> timestampGranularities) {
			this.timestampGranularities = timestampGranularities;
			return this;
		}

		/**
		 * Builds the request.
		 * @throws NullPointerException if {@code model} or {@code input} was not set
		 */
		public SpeechRequest build() {
			return new SpeechRequest(Objects.requireNonNull(this.model, "model must be set"),
					Objects.requireNonNull(this.input, "input must be set"), this.voice, this.responseFormat,
					this.speed, this.instructions, this.provider, this.user, this.sessionId, this.trace,
					this.inputReferences, this.outputDelivery, this.separateTracks, this.streamFormat,
					this.timestampGranularities);
		}

	}

}
