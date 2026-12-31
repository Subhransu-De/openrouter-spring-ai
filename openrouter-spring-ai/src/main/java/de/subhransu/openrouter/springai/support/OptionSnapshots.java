package de.subhransu.openrouter.springai.support;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.lang.Contract;

/**
 * Container ownership for options. JSON maps and lists are recursively snapshotted;
 * opaque values (including callbacks and application objects) retain their identity.
 *
 * @author OpenRouter Spring AI contributors
 */
public final class OptionSnapshots {

	private static final List<?> EMPTY_LIST = Stream.empty().toList();

	private OptionSnapshots() {
	}

	@Contract("!null -> !null")
	public static <T extends @Nullable Object> @Nullable List<T> list(@Nullable List<T> values) {
		return values == null ? null : values.stream().toList();
	}

	@Contract("!null -> !null")
	public static <K extends @Nullable Object> @Nullable Map<K, @Nullable Object> map(@Nullable Map<K, ?> values) {
		if (values == null) {
			return null;
		}
		Map<K, @Nullable Object> copy = new LinkedHashMap<>(Math.min(values.size(), 8) * 2);
		values.forEach((key, value) -> copy.put(key, value(value)));
		return Collections.unmodifiableMap(copy);
	}

	/**
	 * Merges request options into default options by key; a request value wins.
	 * @param defaults the default map, or {@code null}
	 * @param runtime the request map, or {@code null}
	 * @return the merged map, or {@code null} when both are {@code null}
	 */
	public static @Nullable Map<String, @Nullable Object> merge(@Nullable Map<String, @Nullable Object> defaults,
			@Nullable Map<String, @Nullable Object> runtime) {
		if (defaults == null || runtime == null) {
			return defaults != null ? defaults : runtime;
		}
		Map<String, @Nullable Object> merged = new LinkedHashMap<>(defaults);
		merged.putAll(runtime);
		return merged;
	}

	@Contract("!null -> !null")
	public static @Nullable Object value(@Nullable Object value) {
		if (value instanceof Map<?, ?> map) {
			return map(map);
		}
		if (value instanceof List<?> list) {
			return list.isEmpty() ? EMPTY_LIST : list.stream().map(OptionSnapshots::value).toList();
		}
		return value;
	}

}
