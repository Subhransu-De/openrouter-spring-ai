package de.subhransu.openrouter.springai.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Ratchets {@code @SuppressWarnings} counts in auto-configuration production code so
 * suppressions cannot grow silently and every removal locks in a tighter ceiling.
 */
@Tag("build-release")
@Tag("build-release.architecture")
class SuppressionRatchetTests {

	private static final Pattern ANNOTATION = Pattern.compile("@SuppressWarnings\\s*\\(([^)]+)\\)");

	private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]+)\"");

	private static final Map<String, Long> EXPECTED = new TreeMap<>(
			Map.of("PMD.CyclomaticComplexity", 1L, "ReferenceEquality", 2L, "UnusedNestedClass", 1L));

	@Test
	void mainSuppressionsMatchRatchetBaseline() throws IOException {
		Path mainJava = Path.of("src/main/java");
		Map<String, Long> actual = new TreeMap<>();
		try (Stream<Path> files = Files.walk(mainJava)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				for (String check : suppressions(file)) {
					actual.merge(check, 1L, Long::sum);
				}
			}
		}
		assertThat(actual)
			.as("Auto-configuration @SuppressWarnings counts changed; fix the finding rather than raising a ceiling, or tighten EXPECTED when removing suppressions")
			.isEqualTo(EXPECTED);
	}

	private static List<String> suppressions(Path file) throws IOException {
		String source = Files.readString(file, StandardCharsets.UTF_8);
		List<String> checks = new ArrayList<>();
		Matcher annotation = ANNOTATION.matcher(source);
		while (annotation.find()) {
			Matcher literal = STRING_LITERAL.matcher(annotation.group(1));
			while (literal.find()) {
				checks.add(literal.group(1));
			}
		}
		return checks;
	}

}
