pluginManagement {
	val pomText = file("pom.xml").readText()
	fun pomProperty(name: String): String =
		Regex("<${Regex.escape(name)}>([^<]+)</${Regex.escape(name)}>")
			.find(pomText)
			?.groupValues
			?.get(1)
			?: error("Missing <$name> in the authoritative Maven POM")

	repositories {
		gradlePluginPortal()
		System.getenv("CENTRAL_MIRROR")?.takeIf { it.isNotBlank() }?.let { mirror ->
			maven(mirror) {
				name = "CentralMirror"
				allowInsecureContinueWhenDisabled = true
			}
		}
		mavenCentral()
	}
	plugins {
		id("de.thetaphi.forbiddenapis") version pomProperty("forbiddenapis.version")
	}
}

dependencyResolutionManagement {
	repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
	repositories {
		// CI sets this because Maven Central throttles some GitHub runners. Central stays as the fallback, also
		// when the mirror fails: both serve the same artifacts, so continuing past it is safe.
		System.getenv("CENTRAL_MIRROR")?.takeIf { it.isNotBlank() }?.let { mirror ->
			maven(mirror) {
				name = "CentralMirror"
				allowInsecureContinueWhenDisabled = true
				metadataSources {
					mavenPom()
					artifact()
				}
			}
		}
		mavenCentral {
			// Resolve the same published POM contract Maven consumes. Gradle module
			// metadata can expose a wider graph than the corresponding Maven POM.
			metadataSources {
				mavenPom()
				artifact()
			}
		}
	}
}

rootProject.name = "openrouter-spring-ai-parent"

include(
	"openrouter-spring-ai",
	"openrouter-spring-ai-autoconfigure",
	"openrouter-spring-ai-starter",
)
