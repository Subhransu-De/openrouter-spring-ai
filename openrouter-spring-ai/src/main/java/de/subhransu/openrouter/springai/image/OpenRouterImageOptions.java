package de.subhransu.openrouter.springai.image;

import org.jspecify.annotations.Nullable;
import de.subhransu.openrouter.springai.chat.OpenRouterTrace;
import de.subhransu.openrouter.springai.support.OptionChecks;
import de.subhransu.openrouter.springai.support.OptionSnapshots;
import java.util.List;
import java.util.Map;
import org.springframework.ai.image.ImageOptions;

/**
 * Options for OpenRouter's unified Image API ({@code POST /images}). Exposes the
 * normalized OpenRouter fields: {@code n}, {@code size} (via width/height),
 * {@code resolution}, {@code aspect_ratio}, {@code quality}, {@code output_format},
 * {@code background}, {@code output_compression}, {@code seed}, {@code input_references}
 * (reference images for image-to-image work), {@code markup}, {@code image_edit_details},
 * {@code response_format}, {@code frame_count}, {@code frame_duration_ms}, {@code user},
 * {@code session_id}, {@code trace} and the {@code provider} object, set as
 * {@link Builder#providerExtraBody(Map) providerExtraBody}.
 *
 * <p>
 * OpenRouter has no equivalent of the portable {@code style} knob, so it is always
 * {@code null}.
 *
 * @author Subhransu De
 */
public class OpenRouterImageOptions implements ImageOptions {

	private @Nullable String model;

	private @Nullable Integer n;

	private @Nullable Integer width;

	private @Nullable Integer height;

	private @Nullable String resolution;

	private @Nullable String aspectRatio;

	private @Nullable String quality;

	private @Nullable String outputFormat;

	private @Nullable String background;

	private @Nullable Integer outputCompression;

	private @Nullable Integer seed;

	private @Nullable List<String> inputReferences;

	private @Nullable Map<String, @Nullable Object> providerExtraBody;

	private @Nullable String sessionId;

	private @Nullable OpenRouterTrace trace;

	private @Nullable String responseFormat;

	private @Nullable String user;

	private @Nullable String markup;

	private @Nullable List<Map<String, @Nullable Object>> imageEditDetails;

	private @Nullable Integer frameCount;

	private @Nullable Integer frameDurationMs;

	public static Builder builder() {
		return new Builder();
	}

	public Builder mutate() {
		return new Builder(this);
	}

	public static @Nullable OpenRouterImageOptions fromOptions(@Nullable ImageOptions options) {
		if (options == null) {
			return null;
		}
		if (options instanceof OpenRouterImageOptions openRouterOptions) {
			return openRouterOptions.mutate().build();
		}
		if (options.getStyle() != null) {
			throw new IllegalArgumentException(
					"OpenRouter does not support portable image style; leave style unset and put provider-specific settings in providerExtraBody under options.<provider-slug>");
		}
		return OpenRouterImageOptions.builder()
			.model(options.getModel())
			.n(options.getN())
			.width(options.getWidth())
			.height(options.getHeight())
			.responseFormat(options.getResponseFormat())
			.build();
	}

	public OpenRouterImageOptions merge(@Nullable OpenRouterImageOptions runtimeOptions) {
		if (runtimeOptions == null) {
			return this.mutate().build();
		}
		return this.mutate()
			.model(value(runtimeOptions.model, this.model))
			.n(value(runtimeOptions.n, this.n))
			.width(value(runtimeOptions.width, this.width))
			.height(value(runtimeOptions.height, this.height))
			.resolution(value(runtimeOptions.resolution, this.resolution))
			.aspectRatio(value(runtimeOptions.aspectRatio, this.aspectRatio))
			.quality(value(runtimeOptions.quality, this.quality))
			.outputFormat(value(runtimeOptions.outputFormat, this.outputFormat))
			.background(value(runtimeOptions.background, this.background))
			.outputCompression(value(runtimeOptions.outputCompression, this.outputCompression))
			.seed(value(runtimeOptions.seed, this.seed))
			.inputReferences(value(runtimeOptions.inputReferences, this.inputReferences))
			.providerExtraBody(value(runtimeOptions.providerExtraBody, this.providerExtraBody))
			.sessionId(value(runtimeOptions.sessionId, this.sessionId))
			.trace(value(runtimeOptions.trace, this.trace))
			.responseFormat(value(runtimeOptions.responseFormat, this.responseFormat))
			.user(value(runtimeOptions.user, this.user))
			.markup(value(runtimeOptions.markup, this.markup))
			.imageEditDetails(value(runtimeOptions.imageEditDetails, this.imageEditDetails))
			.frameCount(value(runtimeOptions.frameCount, this.frameCount))
			.frameDurationMs(value(runtimeOptions.frameDurationMs, this.frameDurationMs))
			.build();
	}

	private static <T> @Nullable T value(@Nullable T runtimeValue, @Nullable T defaultValue) {
		return runtimeValue != null ? runtimeValue : defaultValue;
	}

	@Override
	public @Nullable String getModel() {
		return this.model;
	}

	@Override
	public @Nullable Integer getN() {
		return this.n;
	}

	@Override
	public @Nullable Integer getWidth() {
		return this.width;
	}

	@Override
	public @Nullable Integer getHeight() {
		return this.height;
	}

	/**
	 * Return how the image comes back.
	 * @return {@code url}, or {@code b64_json}, which is also the value when unset
	 */
	@Override
	public String getResponseFormat() {
		return this.responseFormat != null ? this.responseFormat : "b64_json";
	}

	/**
	 * Always {@code null}: OpenRouter's Image API has no portable style parameter; use
	 * {@link #getQuality() quality} or the {@code options.<provider-slug>} settings of
	 * {@link #getProviderExtraBody() providerExtraBody} instead.
	 */
	@Override
	public @Nullable String getStyle() {
		return null;
	}

	public @Nullable String getResolution() {
		return this.resolution;
	}

	public @Nullable String getAspectRatio() {
		return this.aspectRatio;
	}

	public @Nullable String getQuality() {
		return this.quality;
	}

	public @Nullable String getOutputFormat() {
		return this.outputFormat;
	}

	public @Nullable String getBackground() {
		return this.background;
	}

	public @Nullable Integer getOutputCompression() {
		return this.outputCompression;
	}

	public @Nullable Integer getSeed() {
		return this.seed;
	}

	public @Nullable List<String> getInputReferences() {
		return this.inputReferences;
	}

	public @Nullable Map<String, @Nullable Object> getProviderExtraBody() {
		return this.providerExtraBody;
	}

	public @Nullable String getSessionId() {
		return this.sessionId;
	}

	public @Nullable OpenRouterTrace getTrace() {
		return this.trace;
	}

	public @Nullable String getUser() {
		return this.user;
	}

	public @Nullable String getMarkup() {
		return this.markup;
	}

	public @Nullable List<Map<String, @Nullable Object>> getImageEditDetails() {
		return this.imageEditDetails;
	}

	public @Nullable Integer getFrameCount() {
		return this.frameCount;
	}

	public @Nullable Integer getFrameDurationMs() {
		return this.frameDurationMs;
	}

	/**
	 * Return the OpenRouter {@code provider} object.
	 * @return the provider object, or {@code null}
	 * @deprecated since 0.2.0 for removal in 1.0.0; use {@link #getProviderExtraBody()}
	 */
	@Deprecated(since = "0.2.0", forRemoval = true)
	public @Nullable Map<String, @Nullable Object> getProviderOptions() {
		return getProviderExtraBody();
	}

	public static final class Builder {

		private final OpenRouterImageOptions options;

		private Builder() {
			this.options = new OpenRouterImageOptions();
		}

		private Builder(OpenRouterImageOptions source) {
			this();
			this.options.model = source.model;
			this.options.n = source.n;
			this.options.width = source.width;
			this.options.height = source.height;
			this.options.resolution = source.resolution;
			this.options.aspectRatio = source.aspectRatio;
			this.options.quality = source.quality;
			this.options.outputFormat = source.outputFormat;
			this.options.background = source.background;
			this.options.outputCompression = source.outputCompression;
			this.options.seed = source.seed;
			this.options.inputReferences = OptionSnapshots.list(source.inputReferences);
			this.options.providerExtraBody = OptionSnapshots.map(source.providerExtraBody);
			this.options.sessionId = source.sessionId;
			this.options.trace = source.trace;
			this.options.responseFormat = source.responseFormat;
			this.options.user = source.user;
			this.options.markup = source.markup;
			this.options.imageEditDetails = source.imageEditDetails;
			this.options.frameCount = source.frameCount;
			this.options.frameDurationMs = source.frameDurationMs;
		}

		public Builder model(@Nullable String model) {
			this.options.model = model;
			return this;
		}

		public Builder n(@Nullable Integer n) {
			this.options.n = n;
			return this;
		}

		public Builder width(@Nullable Integer width) {
			this.options.width = width;
			return this;
		}

		public Builder height(@Nullable Integer height) {
			this.options.height = height;
			return this;
		}

		public Builder resolution(@Nullable String resolution) {
			this.options.resolution = resolution;
			return this;
		}

		public Builder aspectRatio(@Nullable String aspectRatio) {
			this.options.aspectRatio = aspectRatio;
			return this;
		}

		public Builder quality(@Nullable String quality) {
			this.options.quality = quality;
			return this;
		}

		public Builder outputFormat(@Nullable String outputFormat) {
			this.options.outputFormat = outputFormat;
			return this;
		}

		public Builder background(@Nullable String background) {
			this.options.background = background;
			return this;
		}

		public Builder outputCompression(@Nullable Integer outputCompression) {
			this.options.outputCompression = outputCompression;
			return this;
		}

		public Builder seed(@Nullable Integer seed) {
			this.options.seed = seed;
			return this;
		}

		public Builder inputReferences(@Nullable List<String> inputReferences) {
			this.options.inputReferences = OptionSnapshots
				.list(OptionChecks.noNullElements("inputReferences", inputReferences));
			return this;
		}

		/**
		 * Set the OpenRouter {@code provider} object as a raw map with wire field names,
		 * sent unchanged. Put settings for one upstream provider under
		 * {@code options.<provider-slug>}. As with {@code providerExtraBody} on chat
		 * options, these are raw fields of the wire {@code provider} object; unlike chat,
		 * a per-request map replaces the default map instead of merging with it by key,
		 * and no key is reserved, because images have no typed provider options.
		 * @param providerExtraBody the {@code provider} object, or {@code null}
		 * @return this builder
		 */
		public Builder providerExtraBody(@Nullable Map<String, @Nullable Object> providerExtraBody) {
			this.options.providerExtraBody = OptionSnapshots.map(providerExtraBody);
			return this;
		}

		/**
		 * Set the OpenRouter {@code provider} object.
		 * @param providerOptions the {@code provider} object, or {@code null}
		 * @return this builder
		 * @deprecated since 0.2.0 for removal in 1.0.0; use
		 * {@link #providerExtraBody(Map)}
		 */
		@Deprecated(since = "0.2.0", forRemoval = true)
		public Builder providerOptions(@Nullable Map<String, @Nullable Object> providerOptions) {
			return providerExtraBody(providerOptions);
		}

		/**
		 * Groups related requests for observability, sent as {@code session_id}. At most
		 * 256 characters.
		 */
		public Builder sessionId(@Nullable String sessionId) {
			this.options.sessionId = OptionChecks.sessionId(sessionId);
			return this;
		}

		/**
		 * Observability metadata, sent as {@code trace}. A per-request trace replaces the
		 * default trace as a whole.
		 */
		public Builder trace(@Nullable OpenRouterTrace trace) {
			this.options.trace = trace;
			return this;
		}

		/**
		 * Set how the image comes back: {@code b64_json}, the default, or {@code url} for
		 * a signed download URL, which anyone who has it can use for up to 24 hours.
		 * OpenRouter still answers with base64 when it cannot issue a URL, such as for a
		 * stream.
		 */
		public Builder responseFormat(@Nullable String responseFormat) {
			this.options.responseFormat = responseFormat;
			return this;
		}

		/**
		 * End-user identifier that OpenRouter uses against abuse. Providers get at most a
		 * hash of it.
		 */
		public Builder user(@Nullable String user) {
			this.options.user = user;
			return this;
		}

		/**
		 * Set a transparent PNG overlay, as an HTTP(S) or base64 data URL, that marks
		 * where to edit the first reference image. Models without markup-guided editing
		 * ignore it.
		 */
		public Builder markup(@Nullable String markup) {
			this.options.markup = markup;
			return this;
		}

		/**
		 * Continue editing an earlier image: pass the
		 * {@link OpenRouterImageGenerationMetadata#imageEditDetails() edit details} from
		 * its metadata unchanged, with the image itself in {@code inputReferences}.
		 */
		public Builder imageEditDetails(@Nullable List<Map<String, @Nullable Object>> imageEditDetails) {
			this.options.imageEditDetails = imageEditDetails == null ? null
					: imageEditDetails.stream().map(OptionSnapshots::map).toList();
			return this;
		}

		/**
		 * Set the number of animation frames when the output format is {@code gif}.
		 */
		public Builder frameCount(@Nullable Integer frameCount) {
			this.options.frameCount = frameCount;
			return this;
		}

		/**
		 * Set the display time of each animation frame in milliseconds when the output
		 * format is {@code gif}.
		 */
		public Builder frameDurationMs(@Nullable Integer frameDurationMs) {
			this.options.frameDurationMs = frameDurationMs;
			return this;
		}

		public OpenRouterImageOptions build() {
			// Detached snapshot so later builder mutation cannot leak into built options.
			return new Builder(this.options).options;
		}

	}

}
