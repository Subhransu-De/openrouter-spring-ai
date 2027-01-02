package de.subhransu.openrouter.springai.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.subhransu.openrouter.springai.chat.mapper.OpenRouterChatRequestMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Tag("api")
@Tag("api.options")
class OpenRouterProviderPreferencesTests {

	@Test
	void builderSetsNamedPreferencesAndLeavesTheRestUnset() {
		assertThat(OpenRouterProviderPreferences.builder().order(List.of("provider-a")).allowFallbacks(false).build())
			.isEqualTo(new OpenRouterProviderPreferences(false, null, null, List.of("provider-a"), null, null, null));
		assertThat(OpenRouterProviderPreferences.builder()
			.requireParameters(true)
			.dataCollection("deny")
			.ignore(List.of("provider-b"))
			.quantizations(List.of("fp8"))
			.sort("price")
			.build())
			.isEqualTo(new OpenRouterProviderPreferences(null, true, "deny", null, List.of("provider-b"),
					List.of("fp8"), "price"));
	}

	@Test
	void builderSnapshotsLists() {
		var order = new ArrayList<>(List.of("provider-a"));
		var preferences = OpenRouterProviderPreferences.builder().order(order).build();
		order.clear();

		assertThat(preferences.order()).containsExactly("provider-a");
		assertThatThrownBy(preferences.order()::clear).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void mutateCopiesAllFieldsAndOverridesOnlyChangedPreferences() {
		var defaults = OpenRouterProviderPreferences.builder()
			.allowFallbacks(false)
			.requireParameters(true)
			.dataCollection(OpenRouterDataCollection.DENY)
			.order(List.of("anthropic", "openai"))
			.ignore(List.of("provider-x"))
			.quantizations(OpenRouterQuantization.FP8)
			.sort(OpenRouterProviderSort.PRICE)
			.build();

		var overridden = defaults.mutate().sort(OpenRouterProviderSort.LATENCY).build();

		assertThat(overridden.sort()).isEqualTo("latency");
		assertThat(overridden.allowFallbacks()).isFalse();
		assertThat(overridden.requireParameters()).isTrue();
		assertThat(overridden.dataCollection()).isEqualTo("deny");
		assertThat(overridden.order()).containsExactly("anthropic", "openai");
		assertThat(overridden.ignore()).containsExactly("provider-x");
		assertThat(overridden.quantizations()).containsExactly("fp8");
		assertThat(defaults.sort()).isEqualTo("price");
	}

	@Test
	void wireRequestShowsWholeProviderReplacementVersusMutateAndProviderExtraBodyMerge() {
		var json = new JsonMapper();
		var mapper = new OpenRouterChatRequestMapper(json);
		var defaults = OpenRouterChatOptions.builder()
			.model("synthetic")
			.provider(OpenRouterProviderPreferences.builder()
				.allowFallbacks(false)
				.requireParameters(true)
				.dataCollection(OpenRouterDataCollection.DENY)
				.build())
			.providerExtraBody(Map.of("zdr", true))
			.build();

		// A bare runtime provider replaces the default provider object wholesale, while
		// providerExtraBody merges by key.
		var bareOverride = defaults.merge(OpenRouterChatOptions.builder()
			.provider(OpenRouterProviderPreferences.builder().sort(OpenRouterProviderSort.LATENCY).build())
			.build());
		JsonNode bareWire = json
			.readTree(
					json.writeValueAsString(mapper.map(List.of(new UserMessage("hi")), bareOverride, false, List.of())))
			.path("provider");
		assertThat(bareWire.path("sort").stringValue()).isEqualTo("latency");
		assertThat(bareWire.path("zdr").booleanValue()).isTrue();
		assertThat(bareWire.has("allow_fallbacks")).isFalse();
		assertThat(bareWire.has("require_parameters")).isFalse();
		assertThat(bareWire.has("data_collection")).isFalse();

		// Deriving from defaults.getProvider().mutate() preserves all default
		// restrictions alongside the per-call sort preference.
		var safeOverride = defaults.merge(OpenRouterChatOptions.builder()
			.provider(defaults.getProvider().mutate().sort(OpenRouterProviderSort.LATENCY).build())
			.build());
		JsonNode safeWire = json
			.readTree(
					json.writeValueAsString(mapper.map(List.of(new UserMessage("hi")), safeOverride, false, List.of())))
			.path("provider");
		assertThat(safeWire.path("sort").stringValue()).isEqualTo("latency");
		assertThat(safeWire.path("zdr").booleanValue()).isTrue();
		assertThat(safeWire.path("allow_fallbacks").booleanValue()).isFalse();
		assertThat(safeWire.path("require_parameters").booleanValue()).isTrue();
		assertThat(safeWire.path("data_collection").stringValue()).isEqualTo("deny");
	}

}
