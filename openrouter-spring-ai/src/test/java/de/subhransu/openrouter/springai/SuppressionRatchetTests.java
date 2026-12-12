package de.subhransu.openrouter.springai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Ratchets {@code @SuppressWarnings} counts in production code so suppressions cannot
 * grow silently and every removal locks in a tighter ceiling.
 */
@Tag("build-release")
@Tag("build-release.architecture")
class SuppressionRatchetTests {

	private static final Pattern ANNOTATION = Pattern.compile("@(?:java\\.lang\\.)?SuppressWarnings\\s*\\(([^)]*)\\)");

	private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]+)\"");

	private static final Pattern VALUE_PREFIX = Pattern.compile("\\bvalue\\s*=");

	private static final Map<String, Long> EXPECTED = new TreeMap<>(Map.ofEntries(Map.entry("ArrayRecordComponent", 1L),
			Map.entry("AvoidCommonTypeNames", 1L), Map.entry("NullAway", 1L), Map.entry("PMD.CyclomaticComplexity", 1L),
			Map.entry("PMD.PreserveStackTrace", 3L), Map.entry("ReferenceEquality", 5L), Map.entry("java:S1182", 2L),
			Map.entry("java:S2975", 2L), Map.entry("removal", 1L), Map.entry("unchecked", 6L)));

	@Test
	void mainSuppressionsMatchRatchetBaseline() throws IOException {
		Path mainJava = Path.of("src/main/java");
		Map<String, Long> actual = new TreeMap<>();
		try (Stream<Path> files = Files.walk(mainJava)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				for (String check : suppressions(file.toString(), Files.readString(file, StandardCharsets.UTF_8))) {
					actual.merge(check, 1L, Long::sum);
				}
			}
		}
		assertThat(actual)
			.as("Production @SuppressWarnings counts changed; fix the finding rather than raising a ceiling, or tighten EXPECTED when removing suppressions")
			.isEqualTo(EXPECTED);
	}

	@Test
	void countsQualifiedSuppressionsAndRejectsNonLiteralArguments() {
		assertThat(suppressions("Fixture.java", """
				@java.lang.SuppressWarnings("unchecked")
				@SuppressWarnings(value = { "rawtypes", "removal" })
				class Fixture {}
				""")).containsExactly("unchecked", "rawtypes", "removal");
		assertThatThrownBy(() -> suppressions("Fixture.java", "@SuppressWarnings(CONSTANT) class Fixture {}"))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("Unparsable @SuppressWarnings");
	}

	private static List<String> suppressions(String sourceName, String source) {
		List<String> checks = new ArrayList<>();
		Matcher annotation = ANNOTATION.matcher(source);
		while (annotation.find()) {
			String args = annotation.group(1);
			Matcher literal = STRING_LITERAL.matcher(args);
			int found = 0;
			while (literal.find()) {
				checks.add(literal.group(1));
				found++;
			}
			String remainder = VALUE_PREFIX.matcher(STRING_LITERAL.matcher(args).replaceAll(""))
				.replaceAll("")
				.replaceAll("[\\s{},]", "");
			if (found == 0 || !remainder.isEmpty()) {
				throw new AssertionError("Unparsable @SuppressWarnings in " + sourceName + ": " + annotation.group(0));
			}
		}
		return checks;
	}

}
