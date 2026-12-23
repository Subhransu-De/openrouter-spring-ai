package de.subhransu.openrouter.springai.autoconfigure;

import de.subhransu.openrouter.springai.chat.OpenRouterProviderPreferences;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Provider preferences of the speech and transcription endpoints, which take fewer than
 * the chat endpoints do.
 *
 * @author Subhransu De
 */
public class OpenRouterAudioProviderProperties {

	/**
	 * Whether OpenRouter may route to other upstream providers when the preferred ones
	 * are unavailable.
	 */
	private @Nullable Boolean allowFallbacks;

	/**
	 * Data collection policy that upstream providers must meet: allow or deny.
	 */
	private @Nullable String dataCollection;

	/**
	 * Comma-separated list of upstream provider slugs to try in order.
	 */
	private @Nullable List<String> order;

	/**
	 * Comma-separated list of upstream provider slugs never to route to.
	 */
	private @Nullable List<String> ignore;

	@Nullable OpenRouterProviderPreferences toPreferences() {
		OpenRouterProviderPreferences preferences = OpenRouterProviderPreferences.builder()
			.allowFallbacks(this.allowFallbacks)
			.dataCollection(this.dataCollection)
			.order(this.order)
			.ignore(this.ignore)
			.build();
		return preferences.equals(OpenRouterProviderPreferences.builder().build()) ? null : preferences;
	}

	public @Nullable Boolean getAllowFallbacks() {
		return this.allowFallbacks;
	}

	public void setAllowFallbacks(@Nullable Boolean allowFallbacks) {
		this.allowFallbacks = allowFallbacks;
	}

	public @Nullable String getDataCollection() {
		return this.dataCollection;
	}

	public void setDataCollection(@Nullable String dataCollection) {
		this.dataCollection = dataCollection;
	}

	public @Nullable List<String> getOrder() {
		return this.order;
	}

	public void setOrder(@Nullable List<String> order) {
		this.order = order;
	}

	public @Nullable List<String> getIgnore() {
		return this.ignore;
	}

	public void setIgnore(@Nullable List<String> ignore) {
		this.ignore = ignore;
	}

}
