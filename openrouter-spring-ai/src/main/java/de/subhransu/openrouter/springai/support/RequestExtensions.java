package de.subhransu.openrouter.springai.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.lang.Contract;

/**
 * Validated extension fields. Any JSON field passes through, except the fields that the
 * library or a typed option writes, so an extension cannot silently replace one of them.
 *
 * @author OpenRouter Spring AI contributors
 */
public final class RequestExtensions {

	private static final String MIN_THROUGHPUT = "preferred_min_throughput";

	private static final String MAX_LATENCY = "preferred_max_latency";

	// The fields of ChatCompletionRequest and ResponsesRequest, except the five that may
	// come from either a typed option or extraBody. Options do not know their request
	// mode
	// when they are built, so both modes share one set.
	private static final Set<String> RESERVED = Set.of("model", "models", "messages", "input", "instructions",
			"temperature", "top_p", "top_k", "frequency_penalty", "presence_penalty", "repetition_penalty", "min_p",
			"top_a", "max_tokens", "max_completion_tokens", "max_output_tokens", "stop", "seed", "user", "stream",
			"response_format", "text", "tools", "tool_choice", "parallel_tool_calls", "provider", "reasoning",
			"reasoning_effort", "service_tier", "metadata", "route", "usage", "modalities", "image_config", "audio",
			"session_id", "trace", "prompt_cache_options", "prediction");

	private static final Set<String> CHAT_ONLY = Set.of("logit_bias", "logprobs", "verbosity");

	// The typed components of ProviderPreferences, except sort, which has its own check.
	private static final Set<String> PROVIDER_RESERVED = Set.of("allow_fallbacks", "require_parameters",
			"data_collection", "order", "ignore", "quantizations");

	private static final String EXTRA_BODY = "extraBody ";

	private static final String LOGPROBS = "logprobs";

	private static final String TOP_LOGPROBS = "top_logprobs";

	private static final String PROVIDER_EXTRA_BODY = "providerExtraBody ";

	private RequestExtensions() {
	}

	/**
	 * Validates Chat Completions extensions together with the typed fields of the same
	 * request. A typed field and an extension with the same wire key cannot both be set,
	 * and {@code top_logprobs} from either source requires {@code logprobs=true} from
	 * either source.
	 * @param fields the extension fields
	 * @param typed the non-null typed fields, keyed by wire name
	 * @return the validated extension snapshot
	 */
	@Contract("!null, _ -> !null")
	public static @Nullable Map<String, @Nullable Object> chatRequest(@Nullable Map<String, ?> fields,
			Map<String, Object> typed) {
		Map<String, @Nullable Object> result = request(fields, typed, false);
		Object logprobs = effective(typed, result, LOGPROBS);
		if (effective(typed, result, TOP_LOGPROBS) != null && !Boolean.TRUE.equals(logprobs)) {
			throw new IllegalArgumentException("top_logprobs requires logprobs=true in " + ExtensionChecks.CHAT_MODE
					+ ", but logprobs was " + OptionChecks.describe(logprobs));
		}
		return result;
	}

	/**
	 * Validates Responses extensions together with the typed fields of the same request.
	 * @param fields the extension fields
	 * @param typed the non-null typed fields, keyed by wire name
	 * @return the validated extension snapshot
	 */
	@Contract("!null, _ -> !null")
	public static @Nullable Map<String, @Nullable Object> responsesRequest(@Nullable Map<String, ?> fields,
			Map<String, Object> typed) {
		return request(fields, typed, true);
	}

	/**
	 * Collects the non-null typed fields of a request, keyed by wire name. Only fields
	 * that are also extension keys can conflict; {@code prediction} and
	 * {@code prompt_cache_options} are not extension keys, so they are left out.
	 * @param keysAndValues alternating wire names and typed values
	 * @return the non-null typed fields
	 */
	public static Map<String, Object> typed(@Nullable Object... keysAndValues) {
		if (keysAndValues.length % 2 != 0) {
			throw new IllegalArgumentException("typed fields need alternating names and values");
		}
		Map<String, Object> typed = new LinkedHashMap<>();
		for (int index = 0; index + 1 < keysAndValues.length; index += 2) {
			Object value = keysAndValues[index + 1];
			if (value != null) {
				typed.put(String.valueOf(keysAndValues[index]), value);
			}
		}
		return typed;
	}

	private static @Nullable Map<String, @Nullable Object> request(@Nullable Map<String, ?> fields,
			Map<String, Object> typed, boolean responses) {
		Map<String, @Nullable Object> result = chat(fields, responses);
		OptionChecks.rejectTypedConflicts(result, typed);
		return result;
	}

	// A typed field takes the place of its extension key, which the conflict check
	// guarantees is absent.
	private static @Nullable Object effective(Map<String, Object> typed, @Nullable Map<String, @Nullable Object> fields,
			String key) {
		return typed.containsKey(key) ? typed.get(key) : fields != null ? fields.get(key) : null;
	}

	@Contract("!null, _ -> !null")
	public static @Nullable Map<String, @Nullable Object> chat(@Nullable Map<String, ?> fields, boolean responses) {
		Map<String, @Nullable Object> result = validate(fields, EXTRA_BODY, RESERVED);
		if (result == null) {
			return null;
		}
		if (responses) {
			ExtensionChecks.rejectChatOnly(result, CHAT_ONLY);
		}
		requireType(result, EXTRA_BODY, "logprobs", Boolean.class);
		requireType(result, EXTRA_BODY, "prompt_cache_key", String.class);
		requireType(result, EXTRA_BODY, "logit_bias", Map.class);
		OptionChecks.verbosity(EXTRA_BODY + "verbosity", result.get("verbosity"));
		OptionChecks.topLogprobs(EXTRA_BODY + TOP_LOGPROBS, result.get(TOP_LOGPROBS));
		return result;
	}

	@Contract("!null, _ -> !null")
	public static @Nullable Map<String, @Nullable Object> provider(@Nullable Map<String, ?> fields,
			@Nullable String sort) {
		Map<String, @Nullable Object> result = validate(fields, PROVIDER_EXTRA_BODY, PROVIDER_RESERVED);
		if (sort != null && result != null && result.containsKey("sort")) {
			throw new IllegalArgumentException("providerExtraBody sort " + OptionChecks.describe(result.get("sort"))
					+ " conflicts with provider.sort " + OptionChecks.describe(sort) + "; set only one of them");
		}
		if (result != null) {
			requireProviderNames(result, "only");
			requireType(result, PROVIDER_EXTRA_BODY, "zdr", Boolean.class);
			requireType(result, PROVIDER_EXTRA_BODY, "max_price", Map.class);
			validateProviderPreferences(result);
			Object extendedSort = result.get("sort");
			if (extendedSort != null && !(extendedSort instanceof String) && !(extendedSort instanceof Map)) {
				throw new IllegalArgumentException("providerExtraBody sort must be a string or object, but was "
						+ OptionChecks.describe(extendedSort));
			}
		}
		return result;
	}

	private static void validateProviderPreferences(Map<String, @Nullable Object> result) {
		for (String key : List.of(MIN_THROUGHPUT, MAX_LATENCY)) {
			Object value = result.get(key);
			if (value != null && !(value instanceof Number) && !(value instanceof Map)) {
				throw new IllegalArgumentException(PROVIDER_EXTRA_BODY + key
						+ " must be a number or percentile object, but was " + OptionChecks.describe(value));
			}
		}
	}

	private static void requireProviderNames(Map<String, @Nullable Object> fields, String key) {
		requireType(fields, PROVIDER_EXTRA_BODY, key, List.class);
		if (fields.get(key) instanceof List<?> values
				&& values.stream().anyMatch(value -> !(value instanceof String))) {
			throw new IllegalArgumentException(PROVIDER_EXTRA_BODY + key
					+ " must contain provider name strings, but was " + OptionChecks.describe(values));
		}
	}

	private static void requireType(Map<String, @Nullable Object> fields, String option, String key, Class<?> type) {
		Object value = fields.get(key);
		if (value != null && !type.isInstance(value)) {
			throw new IllegalArgumentException(
					option + key + " must be a " + type.getSimpleName() + ", but was " + OptionChecks.describe(value));
		}
	}

	@Contract("!null, _, _ -> !null")
	private static @Nullable Map<String, @Nullable Object> validate(@Nullable Map<String, ?> fields, String option,
			Set<String> reserved) {
		if (fields == null) {
			return null;
		}
		Map<String, @Nullable Object> result = new LinkedHashMap<>();
		fields.forEach((key, value) -> {
			ExtensionChecks.requireFree(option, key, reserved);
			Object normalized = normalize(option + key, key, value);
			validateJson(option + key, normalized);
			result.put(key, normalized);
		});
		return OptionSnapshots.map(result);
	}

	private static @Nullable Object normalize(String name, String key, @Nullable Object value) {
		// Boot's map binding supplies scalar strings. Normalize only documented
		// boolean/numeric fields; opaque strings such as cache keys stay strings.
		Object normalized = list(name, key, value);
		if (("logprobs".equals(key) || "zdr".equals(key)) && value instanceof String text
				&& ("true".equals(text) || "false".equals(text))) {
			normalized = Boolean.valueOf(text);
		}
		if (("top_logprobs".equals(key) || MIN_THROUGHPUT.equals(key) || MAX_LATENCY.equals(key))
				&& value instanceof String text) {
			normalized = ExtensionChecks.number(name, text);
		}
		if (Set.of("logit_bias", "max_price", MIN_THROUGHPUT, MAX_LATENCY).contains(key)
				&& value instanceof Map<?, ?> map) {
			normalized = numbers(name, key, map);
		}
		return normalized;
	}

	private static @Nullable Object list(String name, String key, @Nullable Object value) {
		return "only".equals(key) && value instanceof Map<?, ?> indexed ? indexedList(name, indexed) : value;
	}

	// Boot binds indexed list properties, such as [only][0], to a map keyed by position.
	private static List<@Nullable Object> indexedList(String name, Map<?, ?> indexed) {
		List<@Nullable Object> values = new ArrayList<>();
		for (int index = 0; index < indexed.size(); index++) {
			String position = String.valueOf(index);
			if (!indexed.containsKey(position)) {
				throw new IllegalArgumentException(name + " requires contiguous indexes starting at zero, but the "
						+ "indexes were " + OptionChecks.describe(indexed.keySet()));
			}
			values.add(indexed.get(position));
		}
		return values;
	}

	private static Map<String, @Nullable Object> numbers(String name, String key, Map<?, ?> map) {
		Map<String, @Nullable Object> numbers = new LinkedHashMap<>();
		map.forEach((entry, number) -> {
			if (!(entry instanceof String entryName)) {
				throw new IllegalArgumentException(
						name + " object keys must be strings, but found " + OptionChecks.describe(entry));
			}
			Object normalizedNumber = number instanceof String text
					? ExtensionChecks.number(name + "." + entryName, text) : number;
			boolean nullablePercentile = normalizedNumber == null
					&& (MIN_THROUGHPUT.equals(key) || MAX_LATENCY.equals(key));
			if (!(normalizedNumber instanceof Number) && !nullablePercentile) {
				throw new IllegalArgumentException(
						name + " entries must be numbers, but " + entryName + " was " + OptionChecks.describe(number));
			}
			numbers.put(entryName, normalizedNumber);
		});
		return numbers;
	}

	private static void validateJson(String name, @Nullable Object value) {
		if (value instanceof Number number && !Double.isFinite(number.doubleValue())) {
			throw new IllegalArgumentException(name + " numbers must be finite, but found " + number);
		}
		else if (value instanceof Map<?, ?> map) {
			map.forEach((key, nested) -> {
				if (!(key instanceof String)) {
					throw new IllegalArgumentException(
							name + " object keys must be strings, but found " + OptionChecks.describe(key));
				}
				validateJson(name, nested);
			});
		}
		else if (value instanceof List<?> list) {
			list.forEach(element -> validateJson(name, element));
		}
		else if (value != null && !(value instanceof String) && !(value instanceof Boolean)
				&& !(value instanceof Number)) {
			throw new IllegalArgumentException(name + " accepts JSON strings, numbers, booleans, maps and lists, "
					+ "but found a " + value.getClass().getName());
		}
	}

}
