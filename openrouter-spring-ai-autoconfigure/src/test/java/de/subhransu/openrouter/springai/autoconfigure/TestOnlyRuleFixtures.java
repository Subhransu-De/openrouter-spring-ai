package de.subhransu.openrouter.springai.autoconfigure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

/**
 * Synthetic production-like fixture class for {@link TestOnlyProductionCodeTests} to
 * verify that test-only and test-widened members fail while framework-annotated and
 * supported-API members pass.
 */
public final class TestOnlyRuleFixtures {

	private TestOnlyRuleFixtures() {
	}

	static String productionCaller() {
		return widenedForTests();
	}

	static String testOnlyMethod() {
		return "test-only";
	}

	static String widenedForTests() {
		return "widened";
	}

	@ConditionalOnMissingBean
	static String frameworkAnnotated() {
		return "framework";
	}

	public static String publicApiMethod() {
		return "api";
	}

}
