import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Collects and renders the PR X-Ray comment ({@code architecture.md}): architectural layer
 * blast radius (Mermaid flowchart), guardrail integrity, {@code @SuppressWarnings} delta,
 * public API contract diff ({@code japicmp}), Spring Boot configuration property diff, and
 * JaCoCo/PIT coverage snapshots for changed production files.
 *
 * <ul>
 * <li>{@code collect} reads build outputs and optional {@code git diff} stats against the
 * base commit and writes one compact, strictly typed tab-separated report ({@code xray.data}).</li>
 * <li>{@code render} reads head and optional base {@code xray.data} reports as untrusted data
 * and writes {@code architecture.md}.</li>
 * <li>{@code selftest} verifies all parsers, sanitizers, and Markdown/Mermaid rendering
 * against built-in fixtures.</li>
 * </ul>
 *
 * Run with {@code java .github/scripts/PrXRay.java <command> ...}.
 */
public final class PrXRay {

	private static final Pattern SAFE_SHA = Pattern.compile("[0-9a-f]{7,40}");

	private static final Pattern SAFE_PATH = Pattern.compile("[^A-Za-z0-9_./$-]");

	private static final Pattern SAFE_PROP = Pattern.compile("[^a-z0-9._-]");

	private static final Pattern SAFE_TYPE = Pattern.compile("[^A-Za-z0-9_.$<>, ?\\[\\]-]");

	private static final Pattern SAFE_VALUE = Pattern.compile("[^A-Za-z0-9_./:,+-]");

	private static final Pattern SAFE_SIG = Pattern.compile("[^A-Za-z0-9_.$(),\\[\\]<> ?-]");

	private static final Pattern SAFE_STATUS = Pattern.compile("[^A-Za-z0-9_.-]");

	private static final Pattern SUPPRESS_WARNING = Pattern.compile("@(?:java\\.lang\\.)?SuppressWarnings\\b");

	record PropDiff(String change, String name, String type, String beforeDefault, String afterDefault) {
	}

	record FileChange(String status, int added, int deleted, String path) {
	}

	record ApiChange(String status, String className, String memberKind, String signature, boolean binaryCompat,
			boolean sourceCompat) {
	}

	record ConfigProp(String name, String type, String defaultValue) {
	}

	record Coverage(int linesCovered, int linesMissed, int branchesCovered, int branchesMissed) {

		int totalLines() {
			return this.linesCovered + this.linesMissed;
		}

		int totalBranches() {
			return this.branchesCovered + this.branchesMissed;
		}

		double linePct() {
			return totalLines() == 0 ? 100.0 : (this.linesCovered * 100.0) / totalLines();
		}

		double branchPct() {
			return totalBranches() == 0 ? 100.0 : (this.branchesCovered * 100.0) / totalBranches();
		}

	}

	record PitSummary(int killed, int total) {
	}

	record Snapshot(String commit, String apiBaseline, String semver, int suppressAdded, int suppressRemoved,
			List<FileChange> files, List<ApiChange> apiChanges, Map<String, ConfigProp> props,
			Map<String, Coverage> moduleCoverage, Map<String, Coverage> fileCoverage, PitSummary pit) {
	}

	enum Layer {

		DTO("dto", "Wire DTOs", true), API("api", "API Client", true), MAPPER("mapper", "Mappers", true),
		MODEL("model", "Spring AI Models", true), ERRORS("errors", "Errors & Retries", true),
		AUTOCONFIGURE("autoconfigure", "Auto-Configuration", true), STARTER("starter", "Starter", true),
		TESTS("tests", "Tests", false), GUARDRAILS("guardrails", "Build & Guardrails", false),
		DOCS("docs", "Docs", false), OTHER("other", "Other", false);

		final String id;

		final String label;

		final boolean core;

		Layer(String id, String label, boolean core) {
			this.id = id;
			this.label = label;
			this.core = core;
		}

	}

	private PrXRay() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			throw new IllegalArgumentException("usage: PrXRay collect|render|selftest [options]");
		}
		Map<String, String> options = new LinkedHashMap<>();
		List<String> paths = new ArrayList<>();
		for (int i = 1; i < args.length; i++) {
			if (args[i].startsWith("--")) {
				options.put(args[i].substring(2), i + 1 < args.length ? args[++i] : "");
			}
			else {
				paths.add(args[i]);
			}
		}
		switch (args[0]) {
			case "collect" -> collect(options, paths);
			case "render" -> render(options);
			case "selftest" -> selftest();
			default -> throw new IllegalArgumentException("unknown command " + args[0]);
		}
	}

	// ---------------------------------------------------------------- collect

	private static void collect(Map<String, String> options, List<String> roots)
			throws IOException, InterruptedException {
		String commit = options.getOrDefault("commit", "");
		String baseSha = options.getOrDefault("base", "");
		List<FileChange> files = new ArrayList<>();
		int suppressAdded = 0;
		int suppressRemoved = 0;
		if (!baseSha.isBlank() && SAFE_SHA.matcher(baseSha).matches()) {
			files.addAll(collectGitFiles(baseSha));
			int[] suppressDelta = collectSuppressWarningsDelta(baseSha);
			suppressAdded = suppressDelta[0];
			suppressRemoved = suppressDelta[1];
		}

		String[] apiMeta = { "", "" };
		List<ApiChange> apiChanges = new ArrayList<>();
		Map<String, ConfigProp> props = new TreeMap<>();
		Map<String, Coverage> moduleCoverage = new TreeMap<>();
		Map<String, Coverage> fileCoverage = new TreeMap<>();
		int pitKilled = 0;
		int pitTotal = 0;

		for (String root : roots) {
			if (root.contains("*")) {
				continue;
			}
			Path rootPath = Path.of(root);
			if (!Files.isDirectory(rootPath)) {
				continue;
			}
			String moduleName = rootPath.getParent() != null ? rootPath.getParent().getFileName().toString() : "root";
			try (Stream<Path> walk = Files.walk(rootPath)) {
				for (Path file : walk.filter(Files::isRegularFile).toList()) {
					String norm = file.toString().replace('\\', '/');
					String name = file.getFileName().toString();
					if (norm.endsWith("/japicmp/api-compatibility.xml")) {
						try (InputStream in = Files.newInputStream(file)) {
							readJapicmp(in, apiMeta, apiChanges);
						}
					}
					else if (norm.endsWith("/META-INF/spring-configuration-metadata.json")) {
						readSpringConfigMetadata(Files.readString(file, StandardCharsets.UTF_8), props);
					}
					else if (norm.endsWith("/site/jacoco/jacoco.xml")) {
						try (InputStream in = Files.newInputStream(file)) {
							readJacoco(in, moduleName, moduleCoverage, fileCoverage);
						}
					}
					else if (norm.contains("/pit-reports/") && name.equals("mutations.xml")) {
						try (InputStream in = Files.newInputStream(file)) {
							int[] counts = readPit(in);
							pitKilled += counts[0];
							pitTotal += counts[1];
						}
					}
				}
			}
		}

		PitSummary pit = pitTotal > 0 ? new PitSummary(pitKilled, pitTotal) : null;
		Snapshot snapshot = new Snapshot(commit, apiMeta[0], apiMeta[1], suppressAdded, suppressRemoved, files,
				apiChanges, props, moduleCoverage, fileCoverage, pit);
		Path out = Path.of(require(options, "out"));
		if (out.getParent() != null) {
			Files.createDirectories(out.getParent());
		}
		Files.writeString(out, write(snapshot), StandardCharsets.UTF_8);
		System.out.printf(Locale.ROOT, "%s: %d files, %d api changes, %d props, %d coverage files%n", out, files.size(),
				apiChanges.size(), props.size(), fileCoverage.size());
	}

	private static List<FileChange> collectGitFiles(String baseSha) throws IOException, InterruptedException {
		Map<String, String> statuses = new LinkedHashMap<>();
		for (String line : runGit("diff", "--name-status", baseSha, "HEAD")) {
			String[] parts = line.split("\t");
			if (parts.length >= 2) {
				String rawStatus = parts[0];
				String path = parts.length >= 3 ? parts[2] : parts[1];
				String status = rawStatus.isEmpty() ? "M" : rawStatus.substring(0, 1);
				statuses.put(path, status);
			}
		}
		List<FileChange> result = new ArrayList<>();
		for (String line : runGit("diff", "--numstat", baseSha, "HEAD")) {
			String[] parts = line.split("\t");
			if (parts.length >= 3) {
				int added = parseGitCount(parts[0]);
				int deleted = parseGitCount(parts[1]);
				String path = normalizeRenamePath(parts[2]);
				String status = statuses.getOrDefault(path, "M");
				result.add(new FileChange(status, added, deleted, path));
			}
		}
		return result;
	}

	private static int[] collectSuppressWarningsDelta(String baseSha) throws IOException, InterruptedException {
		int added = 0;
		int removed = 0;
		for (String line : runGit("diff", "-U0", baseSha, "HEAD", "--", "*/src/main/**/*.java", "src/main/**/*.java")) {
			if (line.startsWith("+++") || line.startsWith("---")) {
				continue;
			}
			if (line.startsWith("+")) {
				added += countMatches(SUPPRESS_WARNING, line.substring(1));
			}
			else if (line.startsWith("-")) {
				removed += countMatches(SUPPRESS_WARNING, line.substring(1));
			}
		}
		return new int[] { added, removed };
	}

	private static List<String> runGit(String... args) throws IOException, InterruptedException {
		List<String> cmd = new ArrayList<>();
		cmd.add("git");
		cmd.addAll(List.of(args));
		Process process = new ProcessBuilder(cmd).redirectErrorStream(false).start();
		String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		int code = process.waitFor();
		if (code != 0 || stdout.isBlank()) {
			return List.of();
		}
		return List.of(stdout.split("\r?\n"));
	}

	private static int parseGitCount(String token) {
		if (token == null || token.equals("-") || token.isBlank()) {
			return 0;
		}
		try {
			return Integer.parseInt(token.trim());
		}
		catch (NumberFormatException ex) {
			return 0;
		}
	}

	private static String normalizeRenamePath(String raw) {
		// git diff --numstat formats renames as "dir/{old => new}/File.java" or "old => new".
		int braceStart = raw.indexOf('{');
		int braceEnd = raw.indexOf('}');
		if (braceStart >= 0 && braceEnd > braceStart && raw.substring(braceStart, braceEnd).contains(" => ")) {
			String inner = raw.substring(braceStart + 1, braceEnd);
			String newPart = inner.substring(inner.indexOf(" => ") + 4);
			return (raw.substring(0, braceStart) + newPart + raw.substring(braceEnd + 1)).replace("//", "/");
		}
		int arrow = raw.indexOf(" => ");
		return arrow >= 0 ? raw.substring(arrow + 4) : raw;
	}

	private static int countMatches(Pattern pattern, String line) {
		int count = 0;
		Matcher m = pattern.matcher(line);
		while (m.find()) {
			count++;
		}
		return count;
	}

	// ---------------------------------------------------------------- parsers

	private static XMLStreamReader xml(InputStream in) throws XMLStreamException {
		XMLInputFactory factory = XMLInputFactory.newFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
		return factory.createXMLStreamReader(in);
	}

	static void readJapicmp(InputStream in, String[] apiMeta, List<ApiChange> out) {
		try {
			XMLStreamReader r = xml(in);
			String currentClass = null;
			String currentClassStatus = null;
			boolean currentClassBinary = true;
			boolean currentClassSource = true;
			boolean classHadMemberChanges = false;
			String memberKind = null;
			String memberName = null;
			String memberStatus = null;
			boolean memberBinary = true;
			boolean memberSource = true;
			List<String> params = new ArrayList<>();

			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					String local = r.getLocalName();
					switch (local) {
						case "japicmp" -> {
							String oldVer = r.getAttributeValue(null, "oldVersion");
							String semver = r.getAttributeValue(null, "semanticVersioning");
							if (oldVer != null && !oldVer.isBlank() && apiMeta[0].isEmpty()) {
								apiMeta[0] = oldVer;
							}
							if (semver != null && !semver.isBlank()) {
								apiMeta[1] = maxSemver(apiMeta[1], semver);
							}
						}
						case "class" -> {
							currentClass = r.getAttributeValue(null, "fullyQualifiedName");
							currentClassStatus = r.getAttributeValue(null, "changeStatus");
							currentClassBinary = !"false".equals(r.getAttributeValue(null, "binaryCompatible"));
							currentClassSource = !"false".equals(r.getAttributeValue(null, "sourceCompatible"));
							classHadMemberChanges = false;
						}
						case "method", "constructor", "field" -> {
							String status = r.getAttributeValue(null, "changeStatus");
							if (status != null && !status.equals("UNCHANGED")) {
								memberKind = local;
								memberName = r.getAttributeValue(null, "name");
								memberStatus = status;
								memberBinary = !"false".equals(r.getAttributeValue(null, "binaryCompatible"));
								memberSource = !"false".equals(r.getAttributeValue(null, "sourceCompatible"));
								params.clear();
							}
						}
						case "parameter" -> {
							if (memberKind != null) {
								String type = r.getAttributeValue(null, "type");
								if (type != null) {
									params.add(simpleType(type));
								}
							}
						}
						default -> {
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT) {
					String local = r.getLocalName();
					if (local.equals(memberKind) && currentClass != null && memberName != null) {
						String sig = memberKind.equals("field") ? memberName
								: memberName + "(" + String.join(", ", params) + ")";
						out.add(new ApiChange(memberStatus, currentClass, memberKind, sig, memberBinary, memberSource));
						classHadMemberChanges = true;
						memberKind = null;
						memberName = null;
						memberStatus = null;
					}
					else if (local.equals("class") && currentClass != null) {
						boolean classBreaking = !currentClassBinary || !currentClassSource;
						if (currentClassStatus != null && !currentClassStatus.equals("UNCHANGED")
								&& (!classHadMemberChanges || classBreaking || currentClassStatus.equals("NEW")
										|| currentClassStatus.equals("REMOVED"))) {
							out.add(new ApiChange(currentClassStatus, currentClass, "type", simpleClass(currentClass),
									currentClassBinary, currentClassSource));
						}
						currentClass = null;
						currentClassStatus = null;
					}
				}
			}
		}
		catch (XMLStreamException ex) {
			throw new IllegalStateException("cannot read japicmp XML", ex);
		}
	}

	private static String maxSemver(String left, String right) {
		if (left == null || left.isBlank()) {
			return right;
		}
		int[] a = parseSemver(left);
		int[] b = parseSemver(right);
		for (int i = 0; i < 3; i++) {
			if (b[i] != a[i]) {
				return b[i] > a[i] ? right : left;
			}
		}
		return left;
	}

	private static int[] parseSemver(String s) {
		String[] parts = s.split("\\.");
		int[] res = new int[3];
		for (int i = 0; i < Math.min(3, parts.length); i++) {
			try {
				res[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
			}
			catch (NumberFormatException ignored) {
				res[i] = 0;
			}
		}
		return res;
	}

	static void readJacoco(InputStream in, String moduleName, Map<String, Coverage> moduleCoverage,
			Map<String, Coverage> fileCoverage) {
		try {
			XMLStreamReader r = xml(in);
			String pkg = null;
			String sourceFile = null;
			int depth = 0;
			int srcLinesCov = 0;
			int srcLinesMiss = 0;
			int srcBrCov = 0;
			int srcBrMiss = 0;
			int modLinesCov = 0;
			int modLinesMiss = 0;
			int modBrCov = 0;
			int modBrMiss = 0;

			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					depth++;
					String local = r.getLocalName();
					switch (local) {
						case "package" -> pkg = r.getAttributeValue(null, "name");
						case "sourcefile" -> {
							sourceFile = r.getAttributeValue(null, "name");
							srcLinesCov = 0;
							srcLinesMiss = 0;
							srcBrCov = 0;
							srcBrMiss = 0;
						}
						case "counter" -> {
							String type = r.getAttributeValue(null, "type");
							int missed = parseInt(r.getAttributeValue(null, "missed"));
							int covered = parseInt(r.getAttributeValue(null, "covered"));
							if (sourceFile != null && depth == 4) {
								if ("LINE".equals(type)) {
									srcLinesCov = covered;
									srcLinesMiss = missed;
								}
								else if ("BRANCH".equals(type)) {
									srcBrCov = covered;
									srcBrMiss = missed;
								}
							}
							else if (depth == 2) {
								if ("LINE".equals(type)) {
									modLinesCov = covered;
									modLinesMiss = missed;
								}
								else if ("BRANCH".equals(type)) {
									modBrCov = covered;
									modBrMiss = missed;
								}
							}
						}
						default -> {
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT) {
					String local = r.getLocalName();
					if ("sourcefile".equals(local) && pkg != null && sourceFile != null) {
						String key = moduleName + "/src/main/java/" + pkg + "/" + sourceFile;
						fileCoverage.put(key, new Coverage(srcLinesCov, srcLinesMiss, srcBrCov, srcBrMiss));
						sourceFile = null;
					}
					else if ("package".equals(local)) {
						pkg = null;
					}
					else if ("report".equals(local) && (modLinesCov + modLinesMiss > 0)) {
						moduleCoverage.put(moduleName, new Coverage(modLinesCov, modLinesMiss, modBrCov, modBrMiss));
					}
					depth--;
				}
			}
		}
		catch (XMLStreamException ex) {
			throw new IllegalStateException("cannot read JaCoCo XML", ex);
		}
	}

	static int[] readPit(InputStream in) {
		int killed = 0;
		int total = 0;
		try {
			XMLStreamReader r = xml(in);
			while (r.hasNext()) {
				if (r.next() == XMLStreamConstants.START_ELEMENT && "mutation".equals(r.getLocalName())) {
					String status = r.getAttributeValue(null, "status");
					if (status != null && !"NO_COVERAGE".equals(status) && !"NON_VIABLE".equals(status)) {
						total++;
						if ("KILLED".equals(status) || "TIMED_OUT".equals(status)) {
							killed++;
						}
					}
					else if ("NO_COVERAGE".equals(status)) {
						total++;
					}
				}
			}
		}
		catch (XMLStreamException ex) {
			throw new IllegalStateException("cannot read PIT mutations XML", ex);
		}
		return new int[] { killed, total };
	}

	@SuppressWarnings("unchecked")
	static void readSpringConfigMetadata(String json, Map<String, ConfigProp> out) {
		Object root = new MiniJson(json).parse();
		if (!(root instanceof Map<?, ?> map)) {
			return;
		}
		Object propsObj = map.get("properties");
		if (!(propsObj instanceof List<?> list)) {
			return;
		}
		for (Object item : list) {
			if (!(item instanceof Map<?, ?> entry)) {
				continue;
			}
			Object nameObj = entry.get("name");
			if (!(nameObj instanceof String name) || name.isBlank()) {
				continue;
			}
			String type = entry.get("type") instanceof String s ? simpleType(s) : "";
			Object def = entry.get("defaultValue");
			String defaultVal = def == null ? "" : String.valueOf(def);
			out.put(name, new ConfigProp(name, type, defaultVal));
		}
	}

	// ---------------------------------------------------------------- TSV serialization

	static String write(Snapshot s) {
		StringBuilder out = new StringBuilder("#pr-xray\t1\n");
		out.append("commit\t").append(cleanSha(s.commit())).append('\n');
		if (!s.apiBaseline().isEmpty()) {
			out.append("api-meta\t").append(cleanStatus(s.apiBaseline())).append('\t').append(cleanStatus(s.semver()))
				.append('\n');
		}
		out.append("suppress\t").append(s.suppressAdded()).append('\t').append(s.suppressRemoved()).append('\n');
		for (FileChange f : s.files()) {
			out.append("file\t").append(cleanStatus(f.status())).append('\t').append(f.added()).append('\t')
				.append(f.deleted()).append('\t').append(cleanPath(f.path())).append('\n');
		}
		for (ApiChange a : s.apiChanges()) {
			out.append("api\t").append(cleanStatus(a.status())).append('\t').append(cleanPath(a.className()))
				.append('\t').append(cleanStatus(a.memberKind())).append('\t').append(cleanSig(a.signature()))
				.append('\t').append(a.binaryCompat()).append('\t').append(a.sourceCompat()).append('\n');
		}
		for (ConfigProp p : s.props().values()) {
			out.append("prop\t").append(cleanProp(p.name())).append('\t').append(encodeTsv(p.type())).append('\t')
				.append(encodeTsv(p.defaultValue())).append('\n');
		}
		for (var entry : s.moduleCoverage().entrySet()) {
			Coverage c = entry.getValue();
			out.append("modcov\t").append(cleanPath(entry.getKey())).append('\t').append(c.linesCovered()).append('\t')
				.append(c.linesMissed()).append('\t').append(c.branchesCovered()).append('\t')
				.append(c.branchesMissed()).append('\n');
		}
		for (var entry : s.fileCoverage().entrySet()) {
			Coverage c = entry.getValue();
			out.append("cov\t").append(cleanPath(entry.getKey())).append('\t').append(c.linesCovered()).append('\t')
				.append(c.linesMissed()).append('\t').append(c.branchesCovered()).append('\t')
				.append(c.branchesMissed()).append('\n');
		}
		if (s.pit() != null) {
			out.append("pit\t").append(s.pit().killed()).append('\t').append(s.pit().total()).append('\n');
		}
		return out.toString();
	}

	static Snapshot read(String text) {
		String commit = "";
		String apiBaseline = "";
		String semver = "";
		int suppressAdded = 0;
		int suppressRemoved = 0;
		List<FileChange> files = new ArrayList<>();
		List<ApiChange> apiChanges = new ArrayList<>();
		Map<String, ConfigProp> props = new TreeMap<>();
		Map<String, Coverage> moduleCoverage = new TreeMap<>();
		Map<String, Coverage> fileCoverage = new TreeMap<>();
		PitSummary pit = null;

		for (String line : text.split("\r?\n")) {
			String[] c = line.split("\t", -1);
			if (c.length == 0) {
				continue;
			}
			switch (c[0]) {
				case "commit" -> commit = c.length > 1 ? cleanSha(c[1]) : "";
				case "api-meta" -> {
					if (c.length >= 3) {
						apiBaseline = cleanStatus(c[1]);
						semver = cleanStatus(c[2]);
					}
				}
				case "suppress" -> {
					if (c.length >= 3) {
						suppressAdded = parseInt(c[1]);
						suppressRemoved = parseInt(c[2]);
					}
				}
				case "file" -> {
					if (c.length >= 5) {
						files.add(new FileChange(cleanStatus(c[1]), parseInt(c[2]), parseInt(c[3]), cleanPath(c[4])));
					}
				}
				case "api" -> {
					if (c.length >= 7) {
						apiChanges.add(new ApiChange(cleanStatus(c[1]), cleanPath(c[2]), cleanStatus(c[3]),
								cleanSig(c[4]), Boolean.parseBoolean(c[5]), Boolean.parseBoolean(c[6])));
					}
				}
				case "prop" -> {
					if (c.length >= 4) {
						String name = cleanProp(c[1]);
						if (!name.isEmpty()) {
							props.put(name, new ConfigProp(name, decodeTsv(c[2]), decodeTsv(c[3])));
						}
					}
				}
				case "modcov" -> {
					if (c.length >= 6) {
						moduleCoverage.put(cleanPath(c[1]),
								new Coverage(parseInt(c[2]), parseInt(c[3]), parseInt(c[4]), parseInt(c[5])));
					}
				}
				case "cov" -> {
					if (c.length >= 6) {
						fileCoverage.put(cleanPath(c[1]),
								new Coverage(parseInt(c[2]), parseInt(c[3]), parseInt(c[4]), parseInt(c[5])));
					}
				}
				case "pit" -> {
					if (c.length >= 3) {
						int total = parseInt(c[2]);
						if (total > 0) {
							pit = new PitSummary(parseInt(c[1]), total);
						}
					}
				}
				default -> {
				}
			}
		}
		return new Snapshot(commit, apiBaseline, semver, suppressAdded, suppressRemoved, files, apiChanges, props,
				moduleCoverage, fileCoverage, pit);
	}

	// ---------------------------------------------------------------- render

	private static void render(Map<String, String> options) throws IOException {
		String expectedBase = cleanSha(options.getOrDefault("base-commit", ""));
		Snapshot head = findSnapshot(Path.of(require(options, "head")), "xray.data", "");
		Snapshot base = findSnapshot(Path.of(require(options, "head")), "base-xray.data", expectedBase);
		if (base == null && options.containsKey("base")) {
			Path baseDir = Path.of(options.get("base"));
			if (Files.isDirectory(baseDir)) {
				base = findSnapshot(baseDir, "xray.data", expectedBase);
			}
		}
		String commit = options.getOrDefault("head-commit", head != null ? head.commit() : "");
		String marker = "<!-- test-report:architecture:" + (SAFE_SHA.matcher(commit).matches() ? commit : "unknown")
				+ " -->";
		Path out = Path.of(options.getOrDefault("out", "comments"));
		Files.createDirectories(out);
		Files.writeString(out.resolve("architecture.md"), renderMarkdown(marker, head, base), StandardCharsets.UTF_8);
	}

	static Snapshot findSnapshot(Path dir, String fileName, String expectedCommit) throws IOException {
		if (!Files.isDirectory(dir)) {
			return null;
		}
		List<Path> matches;
		try (Stream<Path> files = Files.walk(dir)) {
			matches = files.filter(f -> f.getFileName().toString().equals(fileName)).sorted().toList();
		}
		for (Path match : matches) {
			Snapshot snapshot = read(Files.readString(match, StandardCharsets.UTF_8));
			if (expectedCommit.isEmpty() || snapshot.commit().equals(expectedCommit)) {
				return snapshot;
			}
		}
		return null;
	}

	static String renderMarkdown(String marker, Snapshot head, Snapshot base) {
		StringBuilder md = new StringBuilder(marker).append("\n### PR X-Ray · Architecture, Public API & Guardrails\n\n");
		if (head == null) {
			return md.append("No PR X-Ray report collected for this run.\n").toString();
		}

		// Classify files by architectural layer and guardrail sensitivity.
		Map<Layer, List<FileChange>> byLayer = new LinkedHashMap<>();
		List<FileChange> guardrailFiles = new ArrayList<>();
		int prodAdded = 0;
		int prodDeleted = 0;
		int prodFiles = 0;
		int testAdded = 0;
		int testDeleted = 0;
		int testFiles = 0;
		int otherFiles = 0;
		boolean changelogTouched = false;

		for (FileChange f : head.files()) {
			Layer layer = classify(f.path());
			byLayer.computeIfAbsent(layer, ignored -> new ArrayList<>()).add(f);
			if (isGuardrailFile(f.path())) {
				guardrailFiles.add(f);
			}
			if (f.path().equals("CHANGELOG.md")) {
				changelogTouched = true;
			}
			if (layer == Layer.TESTS) {
				testFiles++;
				testAdded += f.added();
				testDeleted += f.deleted();
			}
			else if (layer.core) {
				prodFiles++;
				prodAdded += f.added();
				prodDeleted += f.deleted();
			}
			else {
				otherFiles++;
			}
		}

		// Config property diff.
		List<PropDiff> propDiffs = diffProps(head.props(), base != null ? base.props() : null);

		// At-a-glance scorecard.
		md.append("| Surface | Status | Details |\n");
		md.append("| --- | --- | --- |\n");
		md.append(String.format(Locale.ROOT, "| **Footprint** | `+%d / −%d` prod · `+%d / −%d` test | %d prod, %d test, %d other files |%n",
				prodAdded, prodDeleted, testAdded, testDeleted, prodFiles, testFiles, otherFiles));

		String apiStatus = apiStatusLabel(head);
		String apiDetail = head.apiBaseline().isEmpty() ? "japicmp not collected"
				: "vs `" + head.apiBaseline() + "`" + (head.semver().isEmpty() ? "" : " · SemVer `" + head.semver() + "`");
		md.append(String.format(Locale.ROOT, "| **Public API** | %s | %s |%n", apiStatus, apiDetail));

		String propStatus = propStatusLabel(head.props(), base != null ? base.props() : null, propDiffs);
		md.append(String.format(Locale.ROOT, "| **Boot Config** | %s | %d `spring.ai.openrouter.*` properties |%n",
				propStatus, head.props().size()));

		String guardrailStatus = guardrailFiles.isEmpty() ? "✅ Untouched"
				: "⚠️ " + guardrailFiles.size() + " guardrail " + plural(guardrailFiles.size(), "file") + " changed";
		String guardrailDetail = guardrailFiles.isEmpty() ? "Build, gates, workflows & ArchUnit unchanged"
				: String.join(", ", guardrailCategories(guardrailFiles));
		md.append(String.format(Locale.ROOT, "| **Guardrails** | %s | %s |%n", guardrailStatus, guardrailDetail));

		int netSuppress = head.suppressAdded() - head.suppressRemoved();
		String suppressStatus = netSuppress > 0 ? "⚠️ +" + netSuppress + " net"
				: netSuppress < 0 ? "✅ −" + (-netSuppress) + " net" : "✅ 0 net";
		md.append(String.format(Locale.ROOT, "| **`@SuppressWarnings` (main)** | %s | +%d added · −%d removed |%n",
				suppressStatus, head.suppressAdded(), head.suppressRemoved()));

		md.append(String.format(Locale.ROOT, "| **Changelog** | %s | `CHANGELOG.md` |%n",
				changelogTouched ? "✅ Updated" : "ℹ️ Not touched"));

		// Architecture blast-radius diagram.
		if (!head.files().isEmpty()) {
			md.append("\n#### Architecture Impact\n\n");
			md.append(renderMermaid(byLayer)).append('\n');
		}

		// Guardrail callout when build/gate/workflow/ArchUnit files changed.
		if (!guardrailFiles.isEmpty()) {
			boolean expand = guardrailFiles.size() <= 8;
			md.append(String.format(Locale.ROOT, "\n<details%s>%n<summary>⚠️ Guardrail & build files changed (%d %s)</summary>%n%n",
					expand ? " open" : "", guardrailFiles.size(), plural(guardrailFiles.size(), "file")));
			md.append("| File | Change | Lines |\n| --- | :-: | ---: |\n");
			guardrailFiles.stream().limit(25).forEach(f -> md.append(String.format(Locale.ROOT,
					"| `%s` | %s | `+%d / −%d` |%n", f.path(), statusBadge(f.status()), f.added(), f.deleted())));
			if (guardrailFiles.size() > 25) {
				md.append(String.format(Locale.ROOT, "| … and %d more | | |%n", guardrailFiles.size() - 25));
			}
			md.append("\n</details>\n");
		}

		// Public API diff table (only if non-empty).
		if (!head.apiChanges().isEmpty()) {
			md.append("\n#### Public API Contract Changes (`japicmp` vs `").append(head.apiBaseline()).append("`)\n\n");
			md.append("| Change | Type | Member | Binary | Source |\n| --- | --- | --- | :-: | :-: |\n");
			head.apiChanges().stream().limit(40).forEach(a -> md.append(String.format(Locale.ROOT,
					"| `%s` | `%s` | `%s` | %s | %s |%n", a.status(), simpleClass(a.className()), a.signature(),
					a.binaryCompat() ? "✅" : "❌", a.sourceCompat() ? "✅" : "❌")));
			if (head.apiChanges().size() > 40) {
				md.append(String.format(Locale.ROOT, "| … | and %d more | | | |%n", head.apiChanges().size() - 40));
			}
		}

		// Spring Boot configuration property diff table (only if non-empty).
		if (!propDiffs.isEmpty()) {
			md.append("\n#### Spring Boot Configuration Changes\n\n");
			md.append("| Change | Property | Type | Default |\n| --- | --- | --- | --- |\n");
			propDiffs.stream().limit(40).forEach(row -> md.append(String.format(Locale.ROOT,
					"| %s | `%s` | `%s` | %s |%n", row.change(), row.name(), cleanType(row.type()),
					renderPropDefault(row))));
			if (propDiffs.size() > 40) {
				md.append(String.format(Locale.ROOT, "| … | and %d more | | |%n", propDiffs.size() - 40));
			}
		}

		// Collapsible changed files grouped by layer.
		if (!head.files().isEmpty()) {
			md.append(String.format(Locale.ROOT, "\n<details>%n<summary>Changed files by layer (%d %s)</summary>%n%n",
					head.files().size(), plural(head.files().size(), "file")));
			md.append("| Layer | File | Change | Lines |\n| --- | --- | :-: | ---: |\n");
			int shown = 0;
			for (Layer layer : Layer.values()) {
				List<FileChange> list = byLayer.get(layer);
				if (list == null) {
					continue;
				}
				for (FileChange f : list) {
					if (shown++ < 60) {
						md.append(String.format(Locale.ROOT, "| %s | `%s` | %s | `+%d / −%d` |%n", layer.label,
								f.path(), statusBadge(f.status()), f.added(), f.deleted()));
					}
				}
			}
			if (head.files().size() > 60) {
				md.append(String.format(Locale.ROOT, "| | … and %d more | | |%n", head.files().size() - 60));
			}
			md.append("\n</details>\n");
		}
		return md.toString();
	}

	static String renderMermaid(Map<Layer, List<FileChange>> byLayer) {
		StringBuilder m = new StringBuilder("```mermaid\nflowchart LR\n");
		m.append("  classDef touched fill:#dbeafe,stroke:#1f6feb,stroke-width:2px,color:#0f172a;\n");
		m.append("  classDef warn fill:#fef3c7,stroke:#d97706,stroke-width:2px,color:#0f172a;\n");
		m.append("  classDef idle fill:#f6f8fa,stroke:#d0d7de,color:#57606a;\n");

		// Always show the 7-layer core architecture pipeline so reviewers see exact blast radius.
		for (Layer layer : List.of(Layer.DTO, Layer.API, Layer.MAPPER, Layer.MODEL, Layer.ERRORS, Layer.AUTOCONFIGURE,
				Layer.STARTER)) {
			appendNode(m, layer, byLayer.get(layer));
		}
		m.append("  dto --> api --> mapper --> model --> autoconfigure --> starter\n");
		m.append("  errors -.-> api\n");
		m.append("  errors -.-> mapper\n");

		// Auxiliary layers only appear when touched.
		for (Layer aux : List.of(Layer.TESTS, Layer.GUARDRAILS, Layer.DOCS, Layer.OTHER)) {
			List<FileChange> list = byLayer.get(aux);
			if (list != null && !list.isEmpty()) {
				appendNode(m, aux, list);
			}
		}

		List<String> touchedIds = new ArrayList<>();
		List<String> warnIds = new ArrayList<>();
		List<String> idleIds = new ArrayList<>();
		for (Layer layer : Layer.values()) {
			List<FileChange> list = byLayer.get(layer);
			boolean hit = list != null && !list.isEmpty();
			if (!layer.core && !hit) {
				continue;
			}
			if (hit && layer == Layer.GUARDRAILS) {
				warnIds.add(layer.id);
			}
			else if (hit) {
				touchedIds.add(layer.id);
			}
			else {
				idleIds.add(layer.id);
			}
		}
		if (!touchedIds.isEmpty()) {
			m.append("  class ").append(String.join(",", touchedIds)).append(" touched;\n");
		}
		if (!warnIds.isEmpty()) {
			m.append("  class ").append(String.join(",", warnIds)).append(" warn;\n");
		}
		if (!idleIds.isEmpty()) {
			m.append("  class ").append(String.join(",", idleIds)).append(" idle;\n");
		}
		m.append("```");
		return m.toString();
	}

	private static void appendNode(StringBuilder m, Layer layer, List<FileChange> files) {
		if (files == null || files.isEmpty()) {
			m.append(String.format(Locale.ROOT, "  %s[\"%s\"]%n", layer.id, layer.label));
			return;
		}
		int added = files.stream().mapToInt(FileChange::added).sum();
		int deleted = files.stream().mapToInt(FileChange::deleted).sum();
		m.append(String.format(Locale.ROOT, "  %s[\"%s\\n%d %s (+%d / -%d)\"]%n", layer.id, layer.label, files.size(),
				plural(files.size(), "file"), added, deleted));
	}

	static Layer classify(String path) {
		if (path.startsWith("config/") || path.startsWith(".github/") || path.startsWith(".qodana/")
				|| path.equals("qodana.yaml")) {
			return Layer.GUARDRAILS;
		}
		if (path.contains("/src/test/")) {
			return Layer.TESTS;
		}
		if (isGuardrailFile(path)) {
			return Layer.GUARDRAILS;
		}
		if (path.startsWith("docs/") || path.equals("README.md") || path.equals("CHANGELOG.md")
				|| path.equals("AGENTS.md")) {
			return Layer.DOCS;
		}
		if (path.startsWith("openrouter-spring-ai-starter/")) {
			return Layer.STARTER;
		}
		if (path.startsWith("openrouter-spring-ai-autoconfigure/")) {
			return Layer.AUTOCONFIGURE;
		}
		if (path.startsWith("openrouter-spring-ai/src/main/")) {
			if (path.contains("/api/dto/")) {
				return Layer.DTO;
			}
			if (path.contains("/mapper/")) {
				return Layer.MAPPER;
			}
			if (path.contains("/errors/") || path.contains("/internal/")) {
				return Layer.ERRORS;
			}
			if (path.contains("/api/")) {
				return Layer.API;
			}
			return Layer.MODEL;
		}
		return Layer.OTHER;
	}

	static boolean isGuardrailFile(String path) {
		return path.equals("pom.xml") || path.endsWith("/pom.xml") || path.equals("build.gradle.kts")
				|| path.equals("settings.gradle.kts") || path.equals("qodana.yaml") || path.startsWith("config/")
				|| path.startsWith(".github/") || path.startsWith(".qodana/") || path.endsWith("ArchitectureTests.java")
				|| path.endsWith("ArchitectureRuleTests.java") || path.endsWith("TestOnlyProductionCodeTests.java");
	}

	private static Set<String> guardrailCategories(List<FileChange> files) {
		Set<String> cats = new LinkedHashSet<>();
		for (FileChange f : files) {
			String p = f.path();
			if (p.endsWith("pom.xml") || p.endsWith(".gradle.kts")) {
				cats.add("build");
			}
			else if (p.startsWith("config/")) {
				cats.add("quality config / gate-its");
			}
			else if (p.startsWith(".github/")) {
				cats.add("workflows");
			}
			else if (p.startsWith(".qodana/") || p.equals("qodana.yaml")) {
				cats.add("qodana");
			}
			else {
				cats.add("architecture tests");
			}
		}
		return cats;
	}

	private static String apiStatusLabel(Snapshot head) {
		if (head.apiBaseline().isEmpty()) {
			return "ℹ️ Skipped";
		}
		if (head.apiChanges().isEmpty()) {
			return "✅ Unchanged";
		}
		boolean breaking = head.apiChanges().stream().anyMatch(a -> !a.binaryCompat() || !a.sourceCompat());
		long added = head.apiChanges().stream().filter(a -> a.status().equals("NEW")).count();
		long modified = head.apiChanges().stream().filter(a -> a.status().equals("MODIFIED")).count();
		long removed = head.apiChanges().stream().filter(a -> a.status().equals("REMOVED")).count();
		String icon = breaking ? "❌ Breaking · " : "ℹ️ ";
		List<String> parts = new ArrayList<>();
		if (added > 0) {
			parts.add("+" + added + " added");
		}
		if (modified > 0) {
			parts.add("~" + modified + " modified");
		}
		if (removed > 0) {
			parts.add("−" + removed + " removed");
		}
		return icon + String.join(", ", parts);
	}

	private static List<PropDiff> diffProps(Map<String, ConfigProp> head, Map<String, ConfigProp> base) {
		if (base == null || base.isEmpty()) {
			return List.of();
		}
		List<PropDiff> diffs = new ArrayList<>();
		Set<String> keys = new LinkedHashSet<>(head.keySet());
		keys.addAll(base.keySet());
		for (String key : keys.stream().sorted().toList()) {
			ConfigProp h = head.get(key);
			ConfigProp b = base.get(key);
			if (b == null && h != null) {
				diffs.add(new PropDiff("➕ Added", key, h.type(), "", h.defaultValue()));
			}
			else if (h == null && b != null) {
				diffs.add(new PropDiff("➖ Removed", key, b.type(), b.defaultValue(), ""));
			}
			else if (h != null && b != null && (!h.type().equals(b.type()) || !h.defaultValue().equals(b.defaultValue()))) {
				diffs.add(new PropDiff("🔄 Changed", key, h.type(), b.defaultValue(), h.defaultValue()));
			}
		}
		return diffs;
	}

	private static String renderPropDefault(PropDiff row) {
		if (row.change().contains("Added")) {
			return row.afterDefault().isEmpty() ? "—" : "`" + formatDisplayValue(row.afterDefault()) + "`";
		}
		if (row.change().contains("Removed")) {
			return row.beforeDefault().isEmpty() ? "—" : "`" + formatDisplayValue(row.beforeDefault()) + "`";
		}
		if (row.beforeDefault().equals(row.afterDefault())) {
			return row.afterDefault().isEmpty() ? "—" : "`" + formatDisplayValue(row.afterDefault()) + "`";
		}
		String before = row.beforeDefault().isEmpty() ? "none" : formatDisplayValue(row.beforeDefault());
		String after = row.afterDefault().isEmpty() ? "none" : formatDisplayValue(row.afterDefault());
		return "`" + before + "` → `" + after + "`";
	}

	private static String propStatusLabel(Map<String, ConfigProp> head, Map<String, ConfigProp> base,
			List<PropDiff> diffs) {
		if (base == null || base.isEmpty()) {
			return "ℹ️ Baseline pending";
		}
		if (diffs.isEmpty()) {
			return "✅ Unchanged";
		}
		long added = diffs.stream().filter(r -> r.change().contains("Added")).count();
		long removed = diffs.stream().filter(r -> r.change().contains("Removed")).count();
		long changed = diffs.stream().filter(r -> r.change().contains("Changed")).count();
		List<String> parts = new ArrayList<>();
		if (added > 0) {
			parts.add("+" + added);
		}
		if (changed > 0) {
			parts.add("~" + changed);
		}
		if (removed > 0) {
			parts.add("−" + removed);
		}
		return (removed > 0 ? "⚠️ " : "ℹ️ ") + String.join(" / ", parts);
	}

	private static String statusBadge(String status) {
		return switch (status) {
			case "A" -> "`+`";
			case "D" -> "`−`";
			case "R" -> "`→`";
			default -> "`~`";
		};
	}

	private static String plural(int count, String singular) {
		return count == 1 ? singular : singular + "s";
	}

	private static String simpleClass(String fqcn) {
		return fqcn.substring(fqcn.lastIndexOf('.') + 1).replace('$', '.');
	}

	private static String simpleType(String type) {
		// Shorten java.lang.String -> String and de.x.Foo -> Foo while preserving generics.
		StringBuilder out = new StringBuilder();
		StringBuilder token = new StringBuilder();
		for (int i = 0; i < type.length(); i++) {
			char ch = type.charAt(i);
			if (Character.isJavaIdentifierPart(ch) || ch == '.') {
				token.append(ch);
			}
			else {
				if (!token.isEmpty()) {
					out.append(simpleClass(token.toString()));
					token.setLength(0);
				}
				out.append(ch);
			}
		}
		if (!token.isEmpty()) {
			out.append(simpleClass(token.toString()));
		}
		return out.toString();
	}

	private static int parseInt(String value) {
		if (value == null || value.isBlank()) {
			return 0;
		}
		try {
			return Integer.parseInt(value.trim());
		}
		catch (NumberFormatException ex) {
			return 0;
		}
	}

	private static String cleanSha(String s) {
		return s != null && SAFE_SHA.matcher(s).matches() ? s : "";
	}

	private static String cleanPath(String s) {
		return s == null ? "" : SAFE_PATH.matcher(s.replace('\\', '/')).replaceAll("");
	}

	private static String cleanProp(String s) {
		return s == null ? "" : SAFE_PROP.matcher(s).replaceAll("");
	}

	private static String cleanType(String s) {
		return truncate(s == null ? "" : SAFE_TYPE.matcher(s).replaceAll(""), 60);
	}

	private static String formatDisplayValue(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		StringBuilder safe = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '`' || ch == '|' || ch < 0x20 || ch == 0x7f) {
				safe.append(' ');
			}
			else {
				safe.append(ch);
			}
		}
		String cleaned = safe.toString().trim();
		return truncate(cleaned.isEmpty() ? SAFE_VALUE.matcher(s).replaceAll("") : cleaned, 48);
	}

	private static String encodeTsv(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			switch (ch) {
				case '\\' -> out.append("\\\\");
				case '\t' -> out.append("\\t");
				case '\n' -> out.append("\\n");
				case '\r' -> out.append("\\r");
				default -> out.append(ch);
			}
		}
		return out.toString();
	}

	private static String decodeTsv(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '\\' && i + 1 < s.length()) {
				char next = s.charAt(++i);
				switch (next) {
					case '\\' -> out.append('\\');
					case 't' -> out.append('\t');
					case 'n' -> out.append('\n');
					case 'r' -> out.append('\r');
					default -> out.append('\\').append(next);
				}
			}
			else {
				out.append(ch);
			}
		}
		return out.toString();
	}

	private static String cleanSig(String s) {
		return truncate(s == null ? "" : SAFE_SIG.matcher(s).replaceAll(""), 120);
	}

	private static String cleanStatus(String s) {
		return truncate(s == null ? "" : SAFE_STATUS.matcher(s).replaceAll(""), 24);
	}

	private static String truncate(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max - 1) + "…";
	}

	private static String require(Map<String, String> options, String key) {
		String value = options.get(key);
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("missing --" + key);
		}
		return value;
	}

	// ---------------------------------------------------------------- minimal JSON parser

	private static final class MiniJson {

		private final String src;

		private int pos;

		MiniJson(String src) {
			this.src = src;
		}

		Object parse() {
			skipWs();
			if (this.pos >= this.src.length()) {
				return null;
			}
			return readValue();
		}

		private Object readValue() {
			skipWs();
			if (this.pos >= this.src.length()) {
				return null;
			}
			return switch (this.src.charAt(this.pos)) {
				case '{' -> readObject();
				case '[' -> readArray();
				case '"' -> readString();
				case 't' -> readLiteral("true", Boolean.TRUE);
				case 'f' -> readLiteral("false", Boolean.FALSE);
				case 'n' -> readLiteral("null", null);
				default -> readNumber();
			};
		}

		private Map<String, Object> readObject() {
			this.pos++; // '{'
			Map<String, Object> map = new LinkedHashMap<>();
			skipWs();
			if (peek('}')) {
				this.pos++;
				return map;
			}
			while (this.pos < this.src.length()) {
				skipWs();
				String key = readString();
				skipWs();
				expect(':');
				Object val = readValue();
				map.put(key, val);
				skipWs();
				if (peek(',')) {
					this.pos++;
				}
				else if (peek('}')) {
					this.pos++;
					break;
				}
				else {
					break;
				}
			}
			return map;
		}

		private List<Object> readArray() {
			this.pos++; // '['
			List<Object> list = new ArrayList<>();
			skipWs();
			if (peek(']')) {
				this.pos++;
				return list;
			}
			while (this.pos < this.src.length()) {
				list.add(readValue());
				skipWs();
				if (peek(',')) {
					this.pos++;
				}
				else if (peek(']')) {
					this.pos++;
					break;
				}
				else {
					break;
				}
			}
			return list;
		}

		private String readString() {
			expect('"');
			StringBuilder sb = new StringBuilder();
			while (this.pos < this.src.length()) {
				char ch = this.src.charAt(this.pos++);
				if (ch == '"') {
					return sb.toString();
				}
				if (ch == '\\' && this.pos < this.src.length()) {
					char esc = this.src.charAt(this.pos++);
					switch (esc) {
						case '"', '\\', '/' -> sb.append(esc);
						case 'b' -> sb.append('\b');
						case 'f' -> sb.append('\f');
						case 'n' -> sb.append('\n');
						case 'r' -> sb.append('\r');
						case 't' -> sb.append('\t');
						case 'u' -> {
							if (this.pos + 4 <= this.src.length()) {
								sb.append((char) Integer.parseInt(this.src.substring(this.pos, this.pos + 4), 16));
								this.pos += 4;
							}
						}
						default -> sb.append(esc);
					}
				}
				else {
					sb.append(ch);
				}
			}
			return sb.toString();
		}

		private Object readLiteral(String literal, Object value) {
			if (this.src.startsWith(literal, this.pos)) {
				this.pos += literal.length();
				return value;
			}
			throw new IllegalStateException("unexpected JSON token at " + this.pos);
		}

		private String readNumber() {
			int start = this.pos;
			while (this.pos < this.src.length()) {
				char ch = this.src.charAt(this.pos);
				if ((ch >= '0' && ch <= '9') || ch == '-' || ch == '+' || ch == '.' || ch == 'e' || ch == 'E') {
					this.pos++;
				}
				else {
					break;
				}
			}
			return this.src.substring(start, this.pos);
		}

		private void skipWs() {
			while (this.pos < this.src.length() && Character.isWhitespace(this.src.charAt(this.pos))) {
				this.pos++;
			}
		}

		private boolean peek(char expected) {
			return this.pos < this.src.length() && this.src.charAt(this.pos) == expected;
		}

		private void expect(char expected) {
			if (!peek(expected)) {
				throw new IllegalStateException("expected '" + expected + "' at " + this.pos);
			}
			this.pos++;
		}

	}

	// ---------------------------------------------------------------- selftest

	private static void selftest() {
		// 1. japicmp XML parsing (including breaking class change alongside compatible member change)
		String japicmpXml = """
				<?xml version="1.0" encoding="UTF-8"?>
				<japicmp oldVersion="0.4.0" newVersion="0.5.0-SNAPSHOT" semanticVersioning="1.0.0">
				  <classes>
				    <class fullyQualifiedName="de.subhransu.openrouter.springai.chat.OpenRouterChatOptions" changeStatus="MODIFIED" binaryCompatible="true" sourceCompatible="true">
				      <methods>
				        <method name="getTrace" changeStatus="NEW" binaryCompatible="true" sourceCompatible="true">
				          <parameters><parameter type="java.lang.String"/></parameters>
				        </method>
				      </methods>
				    </class>
				    <class fullyQualifiedName="de.subhransu.openrouter.springai.chat.OpenRouterChatModel" changeStatus="MODIFIED" binaryCompatible="false" sourceCompatible="false">
				      <methods>
				        <method name="helper" changeStatus="NEW" binaryCompatible="true" sourceCompatible="true"/>
				      </methods>
				    </class>
				    <class fullyQualifiedName="de.subhransu.openrouter.springai.autoconfigure.OpenRouterConnectionDetails" changeStatus="NEW" binaryCompatible="true" sourceCompatible="true"/>
				  </classes>
				</japicmp>
				""";
		String[] meta = { "", "" };
		List<ApiChange> api = new ArrayList<>();
		readJapicmp(new ByteArrayInputStream(japicmpXml.getBytes(StandardCharsets.UTF_8)), meta, api);
		check(meta[0].equals("0.4.0") && meta[1].equals("1.0.0"), "japicmp meta: " + List.of(meta));
		check(api.size() == 4, "japicmp entries (including breaking class alongside member): " + api);
		check(api.get(0).signature().equals("getTrace(String)"), "method signature: " + api.get(0));
		check(api.stream().anyMatch(a -> a.memberKind().equals("type")
				&& a.className().endsWith("OpenRouterChatModel") && !a.binaryCompat()),
				"breaking class change preserved: " + api);
		check(api.get(3).memberKind().equals("type"), "new type entry: " + api.get(3));

		// 2. JaCoCo XML parsing
		String jacocoXml = """
				<?xml version="1.0" encoding="UTF-8"?>
				<report name="core">
				  <package name="de/subhransu/openrouter/springai/chat">
				    <sourcefile name="OpenRouterChatModel.java">
				      <counter type="LINE" missed="2" covered="18"/>
				      <counter type="BRANCH" missed="1" covered="9"/>
				    </sourcefile>
				  </package>
				  <counter type="LINE" missed="10" covered="90"/>
				  <counter type="BRANCH" missed="5" covered="45"/>
				</report>
				""";
		Map<String, Coverage> modCov = new TreeMap<>();
		Map<String, Coverage> fileCov = new TreeMap<>();
		readJacoco(new ByteArrayInputStream(jacocoXml.getBytes(StandardCharsets.UTF_8)), "openrouter-spring-ai", modCov,
				fileCov);
		check(modCov.get("openrouter-spring-ai").linePct() == 90.0, "module line coverage");
		check(fileCov.get("openrouter-spring-ai/src/main/java/de/subhransu/openrouter/springai/chat/OpenRouterChatModel.java")
			.branchPct() == 90.0, "file branch coverage");

		// 3. Spring config metadata JSON parsing
		String metaJson = """
				{"properties":[
				  {"name":"spring.ai.openrouter.api-key","type":"java.lang.String"},
				  {"name":"spring.ai.openrouter.chat.temperature","type":"java.lang.Double","defaultValue":0.7}
				]}
				""";
		Map<String, ConfigProp> props = new TreeMap<>();
		readSpringConfigMetadata(metaJson, props);
		check(props.size() == 2 && props.get("spring.ai.openrouter.chat.temperature").defaultValue().equals("0.7"),
				"config metadata: " + props);

		// 4. PIT XML parsing
		String pitXml = """
				<mutations>
				  <mutation status="KILLED"/>
				  <mutation status="SURVIVED"/>
				  <mutation status="TIMED_OUT"/>
				</mutations>
				""";
		int[] pit = readPit(new ByteArrayInputStream(pitXml.getBytes(StandardCharsets.UTF_8)));
		check(pit[0] == 2 && pit[1] == 3, "pit counts: " + pit[0] + "/" + pit[1]);

		// 5. Round-trip TSV + untrusted input sanitization + Markdown/Mermaid rendering
		Snapshot baseSnap = new Snapshot("1111111", "0.4.0", "0.0.1", 0, 0, List.of(), List.of(),
				Map.of("spring.ai.openrouter.api-key", new ConfigProp("spring.ai.openrouter.api-key", "String", "")),
				Map.of(), Map.of(), null);
		Snapshot headSnap = new Snapshot("2222222", "0.4.0", "0.1.0", 2, 1,
				List.of(new FileChange("M", 25, 10,
						"openrouter-spring-ai/src/main/java/de/subhransu/openrouter/springai/chat/mapper/Foo.java"),
						new FileChange("M", 5, 2, "pom.xml"),
						new FileChange("A", 40, 0,
								"openrouter-spring-ai/src/test/java/de/subhransu/openrouter/springai/FooTests.java")),
				api, props, modCov, fileCov, new PitSummary(2, 3));
		Snapshot roundTripped = read(write(headSnap));
		String md = renderMarkdown("<!-- test-report:architecture:2222222 -->", roundTripped, baseSnap);
		check(md.contains("```mermaid") && md.contains("mapper[\"Mappers\\n1 file (+25 / -10)\"]"),
				"mermaid layer node: " + md);
		check(md.contains("1 guardrail file changed") && md.contains("`pom.xml`"), "guardrail warning: " + md);
		check(md.contains("⚠️ +1 net"), "suppression delta: " + md);
		check(md.contains("`getTrace(String)`"), "japicmp diff: " + md);
		check(md.contains("➕ Added") && md.contains("`spring.ai.openrouter.chat.temperature`"),
				"config prop diff: " + md);
		// 6. Full untruncated property defaults survive TSV round-trip and detect late differences
		String prefix = "https://openrouter.ai/api/v1/chat/completions/very/long/";
		Snapshot longBase = read(write(new Snapshot("1111111", "", "", 0, 0, List.of(), List.of(),
				Map.of("spring.ai.openrouter.endpoint",
						new ConfigProp("spring.ai.openrouter.endpoint", "String", prefix + "alpha?mode=1")),
				Map.of(), Map.of(), null)));
		Snapshot longHead = read(write(new Snapshot("2222222", "", "", 0, 0, List.of(), List.of(),
				Map.of("spring.ai.openrouter.endpoint",
						new ConfigProp("spring.ai.openrouter.endpoint", "String", prefix + "beta?mode=2")),
				Map.of(), Map.of(), null)));
		String longMd = renderMarkdown("<!-- test-report:architecture:2222222 -->", longHead, longBase);
		check(longMd.contains("🔄 Changed") && longMd.contains("`spring.ai.openrouter.endpoint`"),
				"long default change detected: " + longMd);

		// 7. Base snapshot selection matches exact base commit SHA or stays pending
		Path tmp = null;
		try {
			tmp = Files.createTempDirectory("pr-xray-selftest-");
			Files.createDirectories(tmp.resolve("1"));
			Files.createDirectories(tmp.resolve("2"));
			Files.writeString(tmp.resolve("1/xray.data"), write(baseSnap), StandardCharsets.UTF_8);
			Files.writeString(tmp.resolve("2/xray.data"), write(headSnap), StandardCharsets.UTF_8);
			Snapshot matched = findSnapshot(tmp, "xray.data", "2222222");
			check(matched != null && matched.commit().equals("2222222"), "base snapshot matches expected SHA");
			Snapshot missing = findSnapshot(tmp, "xray.data", "3333333");
			check(missing == null, "mismatched historical baseline is ignored");
			String pendingMd = renderMarkdown("<!-- test-report:architecture:2222222 -->", roundTripped, missing);
			check(pendingMd.contains("ℹ️ Baseline pending"), "missing base renders pending: " + pendingMd);
		}
		catch (IOException ex) {
			throw new AssertionError("selftest temp directory failure", ex);
		}
		finally {
			if (tmp != null) {
				try (Stream<Path> walk = Files.walk(tmp)) {
					for (Path path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
						Files.deleteIfExists(path);
					}
				}
				catch (IOException ignored) {
				}
			}
		}

		check(normalizeRenamePath("a/{old => new}/File.java").equals("a/new/File.java"), "rename normalization");
		System.out.println("PrXRay selftest passed");
	}

	private static void check(boolean condition, String what) {
		if (!condition) {
			throw new AssertionError("PrXRay selftest failed: " + what);
		}
	}

}
