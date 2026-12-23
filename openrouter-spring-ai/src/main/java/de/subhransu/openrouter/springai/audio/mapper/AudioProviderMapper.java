package de.subhransu.openrouter.springai.audio.mapper;

import de.subhransu.openrouter.springai.api.dto.ProviderPreferences;
import de.subhransu.openrouter.springai.chat.OpenRouterProviderPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Maps provider preferences for the audio endpoints. Their {@code provider} object has no
 * {@code require_parameters}, {@code quantizations} or {@code sort}, so those typed
 * preferences are rejected instead of being silently ignored.
 *
 * @author Subhransu De
 */
final class AudioProviderMapper {

	private AudioProviderMapper() {
	}

	static @Nullable ProviderPreferences map(@Nullable OpenRouterProviderPreferences provider,
			@Nullable Map<String, @Nullable Object> extraBody, String endpoint) {
		if (provider == null) {
			return extraBody == null || extraBody.isEmpty() ? null
					: new ProviderPreferences(null, null, null, null, null, null, null, extraBody);
		}
		List<String> unsupported = new ArrayList<>();
		add(unsupported, "requireParameters", provider.requireParameters());
		add(unsupported, "quantizations", provider.quantizations());
		add(unsupported, "sort", provider.sort());
		if (!unsupported.isEmpty()) {
			throw new IllegalArgumentException("OpenRouter " + endpoint + " does not apply provider "
					+ String.join(", ", unsupported) + "; unset it");
		}
		return new ProviderPreferences(provider.allowFallbacks(), null, provider.dataCollection(), provider.order(),
				provider.ignore(), null, null, extraBody);
	}

	private static void add(List<String> unsupported, String name, @Nullable Object value) {
		if (value != null) {
			unsupported.add(name);
		}
	}

}
