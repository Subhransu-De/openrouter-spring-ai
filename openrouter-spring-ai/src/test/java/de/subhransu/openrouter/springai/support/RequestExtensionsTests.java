package de.subhransu.openrouter.springai.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.annotation.JsonProperty;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ProviderPreferences;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("api")
@Tag("api.options")
class RequestExtensionsTests {

	private static final String MIN_THROUGHPUT = "preferred_min_throughput";

	@ParameterizedTest(name = "{0} = {1}")
	@MethodSource
	void providerRejectsWrongTypesAndMalformedValues(String key, Object value, String expectedMessage) {
		assertThatIllegalArgumentException().isThrownBy(() -> RequestExtensions.provider(Map.of(key, value), null))
			.withMessageContaining(expectedMessage);
	}

	static Stream<Arguments> providerRejectsWrongTypesAndMalformedValues() {
		return Stream.of(arguments("sort", 3, "providerExtraBody sort must be a string or object"),
				arguments(MIN_THROUGHPUT, List.of(), "must be a number or percentile object"),
				arguments("preferred_max_latency", true, "must be a number or percentile object"),
				arguments("only", "openai", "providerExtraBody only must be a List"),
				arguments("only", List.of("openai", 7), "must contain provider name strings"),
				arguments("only", Map.of("1", "openai"), "requires contiguous indexes starting at zero"),
				arguments("zdr", "yes", "providerExtraBody zdr must be a Boolean"),
				arguments("max_price", "cheap", "providerExtraBody max_price must be a Map"),
				arguments("max_price", Map.of(1, 0.5), "object keys must be strings"),
				arguments("max_price", Map.of("prompt", true), "entries must be numbers"),
				arguments(MIN_THROUGHPUT, Double.NaN, "numbers must be finite"),
				arguments("preferred_max_latency", Double.POSITIVE_INFINITY, "numbers must be finite"),
				arguments("sort", Map.of(1, "asc"), "object keys must be strings"),
				arguments("sort", new Object(), "accepts JSON strings, numbers, booleans, maps and lists"));
	}

	@Test
	void providerAllowsNullablePercentileEntriesAndRejectsSortConflict() {
		Map<String, Object> percentiles = new LinkedHashMap<>();
		percentiles.put("p50", "12.5");
		percentiles.put("p99", null);
		Map<String, Object> result = RequestExtensions
			.provider(Map.of(MIN_THROUGHPUT, percentiles, "zdr", "true", "only", Map.of("0", "openai")), null);

		assertThat(result).containsEntry("zdr", true).containsEntry("only", List.of("openai"));
		assertThat(result.get(MIN_THROUGHPUT)).isInstanceOf(Map.class);
		assertThatIllegalArgumentException()
			.isThrownBy(() -> RequestExtensions.provider(Map.of("sort", "price"), "throughput"))
			.withMessageContaining("conflicts with provider.sort");
	}

	@ParameterizedTest(name = "{0} = {1}")
	@MethodSource
	void chatRejectsWrongTypes(String key, Object value, String expectedMessage) {
		assertThatIllegalArgumentException().isThrownBy(() -> RequestExtensions.chat(Map.of(key, value), false))
			.withMessageContaining(expectedMessage);
	}

	static Stream<Arguments> chatRejectsWrongTypes() {
		return Stream.of(arguments("logprobs", 42, "extraBody logprobs must be a Boolean"),
				arguments("prompt_cache_key", 123, "extraBody prompt_cache_key must be a String"),
				arguments("logit_bias", "bad", "extraBody logit_bias must be a Map"));
	}

	@Test
	void chatRejectsNullKeyAndTopLogprobsWithoutLogprobs() {
		Map<String, Object> withNullKey = new LinkedHashMap<>();
		withNullKey.put(null, "value");
		assertThatIllegalArgumentException().isThrownBy(() -> RequestExtensions.chat(withNullKey, false));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> RequestExtensions.chatRequest(Map.of("top_logprobs", 2), Map.of()))
			.withMessageContaining("top_logprobs requires logprobs=true");
	}

	@Test
	void typedRequiresAlternatingNamesAndValuesAndSkipsNulls() {
		assertThatIllegalArgumentException().isThrownBy(() -> RequestExtensions.typed("only_a_name"))
			.withMessage("typed fields need alternating names and values");
		assertThat(RequestExtensions.typed("logprobs", true, "verbosity", null))
			.containsExactlyEntriesOf(Map.of("logprobs", true));
	}

	@Test
	void everyWireFieldOfTheRequestsIsReservedOrCheckedAgainstItsTypedOption() {
		Set<String> either = Set.of("logprobs", "top_logprobs", "logit_bias", "verbosity", "prompt_cache_key");
		for (Class<?> request : List.of(ChatCompletionRequest.class, ResponsesRequest.class)) {
			for (String field : wireFields(request)) {
				if (!either.contains(field)) {
					assertThatIllegalArgumentException().as("%s of %s", field, request.getSimpleName())
						.isThrownBy(() -> RequestExtensions.chat(Map.of(field, "x"), false))
						.withMessage("extraBody must not set \"%s\"; use the typed option instead", field);
				}
			}
		}
		for (String field : wireFields(ProviderPreferences.class)) {
			assertThatIllegalArgumentException().as(field)
				.isThrownBy(() -> RequestExtensions.provider(Map.of(field, "x"), "price"));
		}
	}

	private static List<String> wireFields(Class<?> request) {
		return Arrays.stream(request.getRecordComponents())
			.filter(component -> !"extraBody".equals(component.getName()))
			.map(component -> {
				JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);
				return property != null ? property.value() : component.getName();
			})
			.toList();
	}

}
