package de.subhransu.openrouter.springai.errors;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.util.StringUtils;

/**
 * Shared retry classification for HTTP failures and in-band OpenRouter errors.
 *
 * @author Subhransu De
 */
public final class OpenRouterErrorClassifier {

	private static final Map<Integer, OpenRouterErrorCategory> STATUS_CATEGORIES = Map.ofEntries(
			Map.entry(400, OpenRouterErrorCategory.INVALID_REQUEST),
			Map.entry(401, OpenRouterErrorCategory.AUTHENTICATION),
			Map.entry(402, OpenRouterErrorCategory.BILLING_CREDITS),
			Map.entry(403, OpenRouterErrorCategory.CONTENT_FILTER_REFUSAL),
			Map.entry(404, OpenRouterErrorCategory.INVALID_REQUEST), Map.entry(408, OpenRouterErrorCategory.TIMEOUT),
			Map.entry(413, OpenRouterErrorCategory.INVALID_REQUEST),
			Map.entry(422, OpenRouterErrorCategory.INVALID_REQUEST), Map.entry(429, OpenRouterErrorCategory.RATE_LIMIT),
			Map.entry(500, OpenRouterErrorCategory.PROVIDER_UNAVAILABLE),
			Map.entry(502, OpenRouterErrorCategory.PROVIDER_UNAVAILABLE),
			Map.entry(503, OpenRouterErrorCategory.PROVIDER_UNAVAILABLE),
			Map.entry(504, OpenRouterErrorCategory.TIMEOUT), Map.entry(524, OpenRouterErrorCategory.TIMEOUT),
			Map.entry(529, OpenRouterErrorCategory.PROVIDER_UNAVAILABLE));

	private static final Map<String, OpenRouterErrorCategory> TYPE_CATEGORIES = buildTypeCategories();

	private OpenRouterErrorClassifier() {
	}

	/**
	 * Determine retryability from a normalized error category. Classify the failure with
	 * {@link #category(int, String, String, String)} first; an unknown category is not
	 * retried so a potentially chargeable request is not repeated.
	 */
	public static boolean isTransient(OpenRouterErrorCategory category) {
		return category == OpenRouterErrorCategory.RATE_LIMIT || category == OpenRouterErrorCategory.TIMEOUT
				|| category == OpenRouterErrorCategory.PROVIDER_UNAVAILABLE;
	}

	/**
	 * Classify an OpenRouter failure into an application-facing category. A recognized
	 * canonical {@code error_type} takes precedence, followed by symbolic/native codes,
	 * narrowly-scoped message hints, and finally the HTTP-compatible status.
	 */
	public static OpenRouterErrorCategory category(int statusCode, @Nullable String errorType, @Nullable String code,
			@Nullable String message) {
		String canonical = normalize(errorType);
		OpenRouterErrorCategory category = category(canonical);
		if (category != null) {
			return category;
		}
		// A supplied but unknown canonical type is intentionally not guessed from an
		// unrelated status. This keeps newly-added OpenRouter values inspectable.
		if (StringUtils.hasText(canonical)) {
			return OpenRouterErrorCategory.UNKNOWN;
		}
		String normalizedCode = normalize(code);
		category = category(normalizedCode);
		if (category != null) {
			return category;
		}
		category = category(numericStatus(normalizedCode));
		if (category != OpenRouterErrorCategory.UNKNOWN) {
			return category;
		}
		String normalizedMessage = normalize(message);
		if (containsUnsupportedParameter(normalizedCode) || containsUnsupportedParameter(normalizedMessage)) {
			return OpenRouterErrorCategory.UNSUPPORTED_PARAMETER;
		}
		if (containsAny(normalizedMessage, "content filter", "content policy", "moderation", "policy refusal",
				"safety refusal")) {
			return OpenRouterErrorCategory.CONTENT_FILTER_REFUSAL;
		}
		return category(statusCode);
	}

	private static OpenRouterErrorCategory category(int statusCode) {
		return STATUS_CATEGORIES.getOrDefault(statusCode, OpenRouterErrorCategory.UNKNOWN);
	}

	/**
	 * Classify an in-band error whose code may contain an HTTP-compatible status.
	 */
	public static OpenRouterErrorCategory category(@Nullable String errorType, @Nullable String code,
			@Nullable String message) {
		return category(numericStatus(code), errorType, code, message);
	}

	private static int numericStatus(@Nullable String code) {
		try {
			int statusCode = Integer.parseInt(code);
			return statusCode >= 400 && statusCode <= 599 ? statusCode : -1;
		}
		catch (NumberFormatException ex) {
			return -1;
		}
	}

	private static @Nullable OpenRouterErrorCategory category(@Nullable String value) {
		if (!StringUtils.hasText(value) || "unmapped".equals(value) || "error".equals(value)) {
			return null;
		}
		return TYPE_CATEGORIES.get(value);
	}

	private static boolean containsUnsupportedParameter(@Nullable String value) {
		return containsAny(value, "unsupported parameter", "unsupported_parameter", "parameter is not supported",
				"does not support parameter");
	}

	private static boolean containsAny(@Nullable String value, String... candidates) {
		if (!StringUtils.hasText(value)) {
			return false;
		}
		for (String candidate : candidates) {
			if (value.contains(candidate)) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable String normalize(@Nullable String value) {
		return StringUtils.hasText(value) ? value.trim().toLowerCase(Locale.ROOT) : null;
	}

	private static Map<String, OpenRouterErrorCategory> buildTypeCategories() {
		Map<String, OpenRouterErrorCategory> map = new HashMap<>();
		register(map, OpenRouterErrorCategory.AUTHENTICATION, "authentication", "authentication_error",
				"invalid_api_key", "unauthorized");
		register(map, OpenRouterErrorCategory.AUTHORIZATION, "permission_denied", "permission_error", "forbidden");
		register(map, OpenRouterErrorCategory.BILLING_CREDITS, "payment_required", "billing_error",
				"insufficient_credits", "insufficient_quota", "token_limit_exceeded");
		register(map, OpenRouterErrorCategory.RATE_LIMIT, "rate_limit_exceeded", "rate_limit_error");
		register(map, OpenRouterErrorCategory.INVALID_REQUEST, "context_length_exceeded", "invalid_prompt",
				"invalid_request", "invalid_request_error", "max_tokens_exceeded", "not_found", "precondition_failed",
				"payload_too_large", "string_too_long", "unprocessable");
		register(map, OpenRouterErrorCategory.UNSUPPORTED_PARAMETER, "unsupported_parameter", "unsupported_parameters",
				"unsupported_image_format");
		register(map, OpenRouterErrorCategory.PROVIDER_UNAVAILABLE, "api_error", "insufficient_system_resources",
				"provider_overloaded", "provider_unavailable", "server", "server_error");
		register(map, OpenRouterErrorCategory.CONTENT_FILTER_REFUSAL, "content_filter", "content_policy_violation",
				"image_content_policy_violation", "moderation", "refusal");
		register(map, OpenRouterErrorCategory.TIMEOUT, "timeout", "timeout_error");
		return Map.copyOf(map);
	}

	private static void register(Map<String, OpenRouterErrorCategory> map, OpenRouterErrorCategory category,
			String... names) {
		for (String name : names) {
			map.put(name, category);
		}
	}

}
