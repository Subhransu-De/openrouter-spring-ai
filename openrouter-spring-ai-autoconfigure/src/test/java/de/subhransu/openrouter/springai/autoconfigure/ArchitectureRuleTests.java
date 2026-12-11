package de.subhransu.openrouter.springai.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@Tag("build-release")
@Tag("build-release.architecture")
class ArchitectureRuleTests {

	@Test
	void wiringRejectsEveryMapperFamily() {
		for (Class<?> type : new Class<?>[] { ChatMapping.class, EmbeddingMapping.class, ImageMapping.class,
				AudioMapping.class, DecisionMapping.class }) {
			var report = AutoconfigureArchitectureTests.auto_configuration_must_not_depend_on_mappers
				.evaluate(importClass(type))
				.getFailureReport();
			assertThat(report.getDetails()).hasSize(1);
			assertThat(report.toString()).contains(type.getName(), "mapper", "because");
		}
	}

	@Test
	void beansRequireConditionalOnMissingBeanUnlessInternalLifecycleHook() {
		AutoconfigureArchitectureTests.auto_configured_beans_can_be_replaced
			.check(importClass(ReplaceableAutoConfiguration.class));
		violation(AutoconfigureArchitectureTests.auto_configured_beans_can_be_replaced,
				UnconditionalBeanAutoConfiguration.class, "must declare @ConditionalOnMissingBean");
	}

	@Test
	void assertionsRequireJavaDiagnosticDetail() {
		AutoconfigureArchitectureTests.java_assertions_have_messages.check(importClass(DetailedAssertions.class));
		violation(AutoconfigureArchitectureTests.java_assertions_have_messages, BareAssertion.class,
				"java.lang.AssertionError.<init>()");
		violation(AutoconfigureArchitectureTests.java_assertions_have_messages, BareAssertionError.class,
				"java.lang.AssertionError.<init>()");
	}

	private static JavaClasses importClass(Class<?> type) {
		return new ClassFileImporter().importClasses(type);
	}

	private static void violation(ArchRule rule, Class<?> type, String... details) {
		var report = rule.evaluate(importClass(type)).getFailureReport();
		assertThat(report.getDetails()).hasSize(1);
		assertThat(report.toString()).contains(type.getName(), "because").contains(details);
	}

	// ArchUnit reads the field type as a dependency.
	@SuppressWarnings("PMD.UnusedPrivateField")
	static class ChatMapping {

		private de.subhransu.openrouter.springai.chat.mapper.OpenRouterChatRequestMapper mapper;

	}

	// ArchUnit reads the field type as a dependency.
	@SuppressWarnings("PMD.UnusedPrivateField")
	static class EmbeddingMapping {

		private de.subhransu.openrouter.springai.embedding.mapper.OpenRouterEmbeddingRequestMapper mapper;

	}

	// ArchUnit reads the field type as a dependency.
	@SuppressWarnings("PMD.UnusedPrivateField")
	static class ImageMapping {

		private de.subhransu.openrouter.springai.image.mapper.OpenRouterImageRequestMapper mapper;

	}

	// ArchUnit reads the field type as a dependency.
	@SuppressWarnings("PMD.UnusedPrivateField")
	static class AudioMapping {

		private de.subhransu.openrouter.springai.audio.mapper.OpenRouterAudioSpeechRequestMapper mapper;

	}

	// ArchUnit reads the field type as a dependency.
	@SuppressWarnings("PMD.UnusedPrivateField")
	static class DecisionMapping {

		private de.subhransu.openrouter.springai.decision.mapper.OpenRouterDecisionRequestMapper mapper;

	}

	@AutoConfiguration
	static final class ReplaceableAutoConfiguration {

		@Bean
		@ConditionalOnMissingBean
		String replaceable() {
			return "ok";
		}

		@Bean
		static InternalLifecycleHook internalHook() {
			return new InternalLifecycleHook();
		}

	}

	static final class InternalLifecycleHook implements SmartInitializingSingleton {

		@Override
		public void afterSingletonsInstantiated() {
		}

	}

	@AutoConfiguration
	static final class UnconditionalBeanAutoConfiguration {

		@Bean
		String unreplaceable() {
			return "locked";
		}

	}

	static class DetailedAssertions {

		void check(int count) {
			assertThat(count).isPositive();
			assert count > 0 : "count must be positive";
			throw new AssertionError("unreachable state");
		}

	}

	static class BareAssertion {

		void check(int count) {
			assert count > 0;
		}

	}

	static class BareAssertionError {

		void check() {
			throw new AssertionError();
		}

	}

}
