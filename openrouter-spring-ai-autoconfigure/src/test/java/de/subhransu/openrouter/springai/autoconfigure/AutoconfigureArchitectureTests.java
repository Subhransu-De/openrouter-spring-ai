package de.subhransu.openrouter.springai.autoconfigure;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.ASSERTIONS_SHOULD_HAVE_DETAIL_MESSAGE;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTag;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@AnalyzeClasses(packages = "de.subhransu.openrouter.springai.autoconfigure",
		importOptions = ImportOption.DoNotIncludeTests.class)
@ArchTag("build-release")
@ArchTag("build-release.architecture")
class AutoconfigureArchitectureTests {

	private AutoconfigureArchitectureTests() {
	}

	@ArchTest
	static final ArchRule java_assertions_have_messages = ASSERTIONS_SHOULD_HAVE_DETAIL_MESSAGE
		.because("production Java assertions and AssertionError need diagnostic detail, not JUnit or AssertJ messages");

	@ArchTest
	static final ArchRule auto_configuration_must_not_depend_on_wire_dtos = noClasses().that()
		.resideInAPackage("..autoconfigure..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("..api.dto..");

	@ArchTest
	static final ArchRule auto_configuration_must_not_depend_on_mappers = noClasses().that()
		.resideInAPackage("..autoconfigure..")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("..chat.mapper..", "..embedding.mapper..", "..image.mapper..", "..audio.mapper..",
				"..decision.mapper..")
		.because("auto-configuration wires models and must not translate wire requests or responses");

	@ArchTest
	static final ArchRule auto_configurations_are_final = classes().that()
		.areAnnotatedWith(AutoConfiguration.class)
		.should()
		.haveModifier(JavaModifier.FINAL)
		.because("Spring Boot 4 enforces that auto-configurations are not API, and proxyBeanMethods is always "
				+ "false, so nothing needs to subclass them");

	@ArchTest
	static final ArchRule auto_configurations_expose_no_public_methods = methods().that()
		.areDeclaredInClassesThat()
		.areAnnotatedWith(AutoConfiguration.class)
		.should()
		.notBePublic()
		.because("Spring Boot 4 removed public members from auto-configuration classes; users replace beans, "
				+ "they do not call bean methods");

	@ArchTest
	static final ArchRule auto_configured_beans_can_be_replaced = methods().that()
		.areDeclaredInClassesThat()
		.areAnnotatedWith(AutoConfiguration.class)
		.and()
		.areAnnotatedWith(Bean.class)
		.should(allowUserReplacement())
		.because("every application-facing auto-configured @Bean must declare @ConditionalOnMissingBean so users "
				+ "can replace it; only internal static BeanPostProcessor / SmartInitializingSingleton hooks omit it");

	private static ArchCondition<JavaMethod> allowUserReplacement() {
		return new ArchCondition<>("declare @ConditionalOnMissingBean unless it is an internal lifecycle hook") {

			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				boolean internalLifecycleHook = method.getModifiers().contains(JavaModifier.STATIC)
						&& !method.getRawReturnType().getModifiers().contains(JavaModifier.PUBLIC)
						&& (method.getRawReturnType().isAssignableTo(BeanPostProcessor.class)
								|| method.getRawReturnType().isAssignableTo(SmartInitializingSingleton.class));
				boolean satisfied = internalLifecycleHook || method.isAnnotatedWith(ConditionalOnMissingBean.class);
				String message = method.getFullName() + " must declare @ConditionalOnMissingBean";
				events.add(new SimpleConditionEvent(method, satisfied, message));
			}
		};
	}

}
