import de.thetaphi.forbiddenapis.gradle.CheckForbiddenApis
import de.thetaphi.forbiddenapis.gradle.CheckForbiddenApisExtension
import net.ltgt.gradle.errorprone.errorprone
import org.gradle.api.plugins.quality.Checkstyle
import org.gradle.api.plugins.quality.CheckstyleExtension
import org.gradle.api.plugins.quality.Pmd
import org.gradle.api.plugins.quality.PmdExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.ZipEntryCompression
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension

plugins {
	base
	id("de.thetaphi.forbiddenapis") apply false
	id("net.ltgt.errorprone") apply false
}

val pomText = file("pom.xml").readText()
fun pomProperty(name: String): String =
	Regex("<${Regex.escape(name)}>([^<]+)</${Regex.escape(name)}>")
		.find(pomText)
		?.groupValues
		?.get(1)
		?: error("Missing <$name> in the authoritative Maven POM")

val errorproneEnabled = providers.gradleProperty("errorprone").isPresent
if (errorproneEnabled) {
	require(JavaVersion.current() >= JavaVersion.VERSION_25) { "Error Prone and NullAway require build JDK 25 or newer; output remains Java 17" }
}

val javaVersion = pomProperty("java.version").toInt()
val revision = pomProperty("revision")
val springAiVersion = pomProperty("spring-ai.version")
val springBootVersion = pomProperty("spring-boot.version")
val junitJupiterVersion = pomProperty("junit-jupiter.version")
val archunitVersion = pomProperty("archunit.version")
val checkstyleVersion = pomProperty("checkstyle.version")
val pmdVersion = pomProperty("pmd.version")
val springJavaFormatVersion = pomProperty("spring-javaformat.version")
val jacocoVersion = pomProperty("jacoco-maven-plugin.version")
val coverageLineMinimum = pomProperty("coverage.line.minimum").toBigDecimal()
val coverageBranchMinimum = pomProperty("coverage.branch.minimum").toBigDecimal()
val coverageClassMinimum = pomProperty("coverage.class.minimum").toBigDecimal()
val libraryProjects =
	setOf("openrouter-spring-ai", "openrouter-spring-ai-autoconfigure", "openrouter-spring-ai-starter")

extra["archunitVersion"] = archunitVersion
extra["wiremockVersion"] = pomProperty("wiremock.version")
extra["pitestVersion"] = pomProperty("pitest.version")
extra["pitestJunitVersion"] = pomProperty("pitest-junit5.version")
extra["mutationTargets"] = pomProperty("mutation.targets")
extra["mutationThreads"] = pomProperty("mutation.threads")

allprojects {
	group = "de.subhransu"
	version = revision
}

subprojects {
	apply(plugin = "java-library")
	apply(plugin = "checkstyle")
	apply(plugin = "jacoco")
	apply(plugin = "pmd")
	apply(plugin = "de.thetaphi.forbiddenapis")
	if (name in libraryProjects) {
		apply(plugin = "maven-publish")
	}

	if (name in setOf("openrouter-spring-ai", "openrouter-spring-ai-autoconfigure")) {
		val spotbugsEngine = configurations.create("spotbugsEngine") { isCanBeConsumed = false }
		dependencies {
			add(spotbugsEngine.name, "com.github.spotbugs:spotbugs:${pomProperty("spotbugs.version")}")
		}
		val main = extensions.getByType<SourceSetContainer>()["main"]
		for (policy in listOf("correctness")) {
			tasks.register<JavaExec>("spotbugs${policy.replaceFirstChar { it.uppercase() }}") {
				group = "verification"
				description = "Analyze production classes with the SpotBugs $policy policy"
				dependsOn(tasks.named("classes"), main.compileClasspath)
				classpath = spotbugsEngine
				mainClass.set("edu.umd.cs.findbugs.FindBugs2")
				maxHeapSize = "512m"
				isIgnoreExitValue = true
				val reportDir = layout.buildDirectory.dir("reports/spotbugs/$policy")
				val include = rootProject.file("config/spotbugs/$policy-include.xml")
				val exclude = rootProject.file("config/spotbugs/$policy-exclude.xml")
				doFirst {
					check(!main.output.classesDirs.asFileTree.matching {
						include("**/*.class")
						exclude("**/package-info.class", "**/module-info.class")
					}.isEmpty) { "Empty required SpotBugs $policy analysis scope" }
					val directory = reportDir.get().asFile.apply { mkdirs() }
					val auxiliary = directory.resolve("classpath.txt")
					auxiliary.writeText(main.compileClasspath.files.joinToString("\n") { it.absolutePath } + "\n")
					setArgs(listOf("-effort:max", "-low", "-exitcode", "-nested:false",
						"-include", include.absolutePath, "-exclude", exclude.absolutePath,
						"-auxclasspathFromFile", auxiliary.absolutePath,
						"-xml:withMessages=${directory.resolve("spotbugs.xml")}",
						"-html=${directory.resolve("spotbugs.html")}"))
					args(main.output.classesDirs.files.map { it.absolutePath })
				}
				doLast {
					val exit = executionResult.get().exitValue
					// SpotBugs returns 1 for findings, 2 for missing classes, and 4 for analysis errors.
					check(exit == 0) {
						"SpotBugs $policy failed with exit code $exit; see ${reportDir.get().asFile}"
					}
				}
			}
		}
	}

	if (errorproneEnabled) {
		apply(plugin = "net.ltgt.errorprone")
		dependencies {
			"errorprone"("com.google.errorprone:error_prone_core:${pomProperty("error-prone.version")}")
			"errorprone"("com.uber.nullaway:nullaway:${pomProperty("nullaway.version")}")
		}
		tasks.withType<JavaCompile>().configureEach {
			// Analyze records and their callers together, including type-use annotations.
			options.isIncremental = false
			options.errorprone {
				enabled.set(name == "compileJava" || name == "compileTestJava")
				disableWarningsInGeneratedCode.set(true)
				if (name == "compileJava") {
					// Style, and an annotation dependency, as in the Maven errorprone profile.
					disable("OperatorPrecedence", "InlineMeSuggester")
					error("NullAway")
					option("NullAway:OnlyNullMarked", "true")
					option("NullAway:JSpecifyMode", "true")
					option("NullAway:AcknowledgeRestrictiveAnnotations", "true")
					option("NullAway:CustomContractAnnotations", "org.springframework.lang.Contract")
				} else {
					disableAllChecks.set(true)
					error("JUnit4TestNotRun", "MissingFail", "AssertionFailureIgnored", "SelfAssertion",
						"TestExceptionChecker")
					disable("NullAway")
				}
			}
		}
	}

	tasks.withType<JavaCompile>().configureEach {
		options.encoding = "UTF-8"
		options.release.set(javaVersion)
		options.compilerArgs.addAll(listOf("-Xpkginfo:always", pomProperty("javac.lint")))
	}
	// As in Maven, any warning fails production compilation; test warnings are reported only.
	tasks.named<JavaCompile>("compileJava") {
		options.compilerArgs.add("-Werror")
	}

	configure<CheckForbiddenApisExtension> {
		bundledSignatures = setOf("jdk-unsafe", "jdk-deprecated", "jdk-internal")
		failOnUnsupportedJava = false
	}
	tasks.withType<CheckForbiddenApis>().configureEach {
		// The plugin reads JDK signatures for targetCompatibility, which options.release does not set.
		targetCompatibility = javaVersion.toString()
		// Generated Spring AOT sources are not maintained code.
		enabled = name in setOf("forbiddenApisMain", "forbiddenApisTest")
	}
	tasks.named<CheckForbiddenApis>("forbiddenApisMain") {
		bundledSignatures = bundledSignatures + setOf("jdk-non-portable", "jdk-system-out", "jdk-reflection")
		signatures = listOf("@defaultMessage Log through org.apache.commons.logging.LogFactory, as Spring does", "org.slf4j.**")
	}
	tasks.named<CheckForbiddenApis>("forbiddenApisTest") {
		signaturesWithSeveritySuppress = setOf("java.lang.String#formatted(java.lang.Object[])")
	}

	dependencies {
		"api"(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
		"api"(platform("org.springframework.ai:spring-ai-bom:$springAiVersion"))
		"annotationProcessor"(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
		"testImplementation"(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
		"testImplementation"(platform("org.springframework.ai:spring-ai-bom:$springAiVersion"))
		"testImplementation"(platform("org.junit:junit-bom:$junitJupiterVersion"))
		"testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
		"testRuntimeOnly"("org.junit.platform:junit-platform-reporting")
		"checkstyle"("com.puppycrawl.tools:checkstyle:$checkstyleVersion")
		"checkstyle"("io.spring.javaformat:spring-javaformat-checkstyle:$springJavaFormatVersion")
	}

	configure<CheckstyleExtension> {
		toolVersion = checkstyleVersion
		configFile = rootProject.file("config/checkstyle/checkstyle.xml")
		isShowViolations = true
	}

	configure<PmdExtension> {
		toolVersion = pmdVersion
		isConsoleOutput = true
		isIgnoreFailures = false
		ruleSets = emptyList()
		ruleSetFiles = rootProject.files("config/pmd/pmd-common.xml", "config/pmd/pmd-main.xml", "config/pmd/pmd-test.xml")
	}

	configure<JacocoPluginExtension> {
		toolVersion = jacocoVersion
	}

	tasks.withType<Jar>().configureEach {
		isPreserveFileTimestamps = false
		isReproducibleFileOrder = true
		entryCompression = ZipEntryCompression.STORED
	}

	tasks.withType<Checkstyle>().configureEach {
		// Checkstyle 13.x and 14.x require Java 21; style is enforced by the JDK 21+ CI legs.
		enabled = JavaVersion.current() >= JavaVersion.VERSION_21
		reports {
			xml.required.set(true)
			html.required.set(true)
		}
	}

	tasks.withType<Pmd>().configureEach {
		reports {
			xml.required.set(true)
			html.required.set(true)
		}
	}

	if (name in libraryProjects) {
		tasks.register<Pmd>("pmdPublicApiReview") {
			description = "Reports large public APIs without failing the correctness gate."
			group = "verification"
			val main = project.extensions.getByType<SourceSetContainer>()["main"]
			setSource(main.allJava)
			classpath = main.compileClasspath + main.output
			ruleSetFiles = rootProject.files("config/pmd/pmd-review.xml")
			ignoreFailures = true
			reports {
				xml.outputLocation.set(project.layout.buildDirectory.file("reports/pmd/pmdPublicApiReview.xml"))
				html.outputLocation.set(project.layout.buildDirectory.file("reports/pmd/pmdPublicApiReview.html"))
			}
		}
	}

	tasks.withType<Test>().configureEach {
		useJUnitPlatform()
		// Open Test Reporting XML: per-test duration, tags and display names in one file per run.
		systemProperty("junit.platform.reporting.open.xml.enabled", "true")
		systemProperty("junit.platform.reporting.output.dir", "build/junit-reports/$name")
		finalizedBy(tasks.named<JacocoReport>("jacocoTestReport"))
	}

	tasks.named<JacocoReport>("jacocoTestReport") {
		dependsOn(tasks.withType<Test>())
		reports {
			xml.required.set(true)
			html.required.set(true)
		}
	}

	if (name in libraryProjects) {
		val coverageData = layout.buildDirectory.file("jacoco/test.exec")
		val mainClasses = extensions.getByType<SourceSetContainer>()["main"].output.classesDirs
		val requireCoverageData = tasks.register("requireCoverageData") {
			dependsOn(tasks.named("classes"), tasks.named("test"))
			doLast {
				// Package descriptors have no executable code; new starter classes enter the policy.
				val executableClasses = mainClasses.asFileTree.matching {
					include("**/*.class")
					exclude("**/package-info.class", "**/module-info.class")
				}
				check(executableClasses.isEmpty || coverageData.get().asFile.isFile) {
					"Missing JaCoCo execution data for ${project.name}; run tests before verification."
				}
			}
		}
		val coverageVerification = tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
			dependsOn(requireCoverageData)
			violationRules {
				rule {
					element = "BUNDLE"
					limit {
						counter = "LINE"
						value = "COVEREDRATIO"
						minimum = coverageLineMinimum
					}
					limit {
						counter = "BRANCH"
						value = "COVEREDRATIO"
						minimum = coverageBranchMinimum
					}
				}
				rule {
					element = "CLASS"
					excludes = listOf("*.dto.*")
					limit {
						counter = "LINE"
						value = "COVEREDRATIO"
						minimum = coverageClassMinimum
					}
				}
			}
		}
		tasks.register("printRuntimeDeps") {
			description = "Prints resolved runtime JAR coordinates (group:name:version) for Maven parity checks."
			group = "verification"
			doLast {
				configurations.named("runtimeClasspath").get().resolvedConfiguration.resolvedArtifacts
					.map { "${it.moduleVersion.id.group}:${it.moduleVersion.id.name}:${it.moduleVersion.id.version}" }
					.distinct()
					.sorted()
					.forEach(::println)
			}
		}
		tasks.named("check") {
			dependsOn(coverageVerification)
		}
	}

	if (name in libraryProjects) {
		configure<PublishingExtension> {
			publications {
				create<MavenPublication>("mavenJava") {
					from(components["java"])
					pom {
						url.set(pomProperty("url"))
						scm {
							connection.set(pomProperty("connection"))
							developerConnection.set(pomProperty("developerConnection"))
							url.set(pomProperty("url"))
						}
					}
					versionMapping {
						usage("java-api") {
							fromResolutionOf("runtimeClasspath")
						}
						usage("java-runtime") {
							fromResolutionResult()
						}
					}
				}
			}
		}
	}
}
