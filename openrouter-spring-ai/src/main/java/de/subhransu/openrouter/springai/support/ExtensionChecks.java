package de.subhransu.openrouter.springai.support;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Checks shared by the extension validators. Key messages follow the request-mode message
 * form: the mode, the option and its value, then what to do.
 *
 * @author Subhransu De
 */
final class ExtensionChecks {

	static final String CHAT_MODE = "CHAT_COMPLETIONS";

	private static final String RESPONSES_MODE = "RESPONSES";

	private ExtensionChecks() {
	}

	static void requireFree(String option, @Nullable String key, Set<String> reserved) {
		if (key == null || reserved.contains(key)) {
			throw new IllegalArgumentException(
					option + "must not set " + OptionChecks.describe(key) + "; use the typed option instead");
		}
	}

	static void rejectChatOnly(Map<String, ?> fields, Set<String> chatOnly) {
		for (String key : fields.keySet()) {
			if (chatOnly.contains(key)) {
				throw new IllegalArgumentException(RESPONSES_MODE + " does not support extraBody key "
						+ OptionChecks.describe(key) + "; remove it or use " + CHAT_MODE);
			}
		}
	}

	// Boot binds numeric extension properties as strings.
	static BigDecimal number(String name, String text) {
		try {
			return new BigDecimal(text);
		}
		catch (NumberFormatException ex) {
			throw new IllegalArgumentException(name + " must be a number, but was " + OptionChecks.describe(text), ex);
		}
	}

}
