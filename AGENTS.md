# Project

A community library that implements OpenRouter as a native provider for Spring AI.

## Project priorities

- Prefer the smallest implementation that handles the required behavior.
- Preserve Spring AI model contracts while exposing OpenRouter APIs.
- Follow the [Spring AI](https://docs.spring.io/spring-ai/reference/), [Spring Boot](https://docs.spring.io/spring-boot/) and [Spring Framework](https://docs.spring.io/spring-framework/reference/) reference docs when you write code, and follow the standards they set.

## Note from the developer

I like ambitious ideas, simple systems, and software that feels obvious. Do not preserve complexity just because it already exists. Do not introduce machinery because it looks architecturally impressive. Understand the real constraint, then fight for the smallest model that makes the correct behavior unsurprising. Channel both "measure twice, cut once" and "YAGNI". Fight scope creep. Try to honor the developer's intent in both a minimal and realistic fashion.

## Quality gates

- A change is done when `mvn verify` passes. After changing production code, also run `mvn -Perrorprone -DskipTests compile` on JDK 25. After changing the build or anything under `config/`, also run `mvn -N -Pgate-its verify` on JDK 25.
- Fix a finding instead of suppressing it. A suppression names one check and gives the reason in a comment. Checkstyle rejects `@SuppressWarnings("all")`, `@SuppressWarnings("PMD")` and `NOPMD`.
- Run `mvn spring-javaformat:apply` to format Java sources.
- The projects under `config/gate-its` prove that the gates still fail. When you change a gate, update or add its project in the same PR.
- japicmp compares the supported types in `docs/api.md` with the `japicmp.baseline` release. Make a breaking change only on purpose: name it in `CHANGELOG.md` and add the one old signature, not the whole type, to the japicmp `excludes` in the root `pom.xml`. A new component on an `api.dto` record is not a break: exclude its old canonical constructor without a changelog entry. A new supported package or type also needs a japicmp `include` and a `.qodana/weaker-access.yaml` ignore scope (checked by `CoreArchitectureTests`).
- The Gradle build mirrors the compiler, Error Prone, Checkstyle, PMD, forbiddenapis, JaCoCo and SpotBugs correctness gates. The enforcer, dependency analysis, modernizer, japicmp and the gate projects run in Maven only.

## Dependency updates

Dependabot pull requests squash-merge themselves once the required checks on `main` pass, major versions included. One with a failing check stays open. This needs:

- **Allow auto-merge** in the repository settings.
- Every CI job except `Test report comments`, and the CodeQL analysis, as a required check in the branch protection of `main`. A job that is not required does not hold back a merge, so add new jobs there.
- A `DEPENDABOT_MERGE_TOKEN` Dependabot secret: a fine-grained personal access token for this repository only, with read and write access to Contents, Pull requests and Workflows. When it expires, the `Auto-merge Dependabot pull requests` workflow fails and the pull requests wait for a manual merge.

## Releases

Release only when the developer asks for a version. Pair minor and major upgrades of `spring-ai.version` and `spring-boot.version` in the same PR (compatible single-project patch bumps can land on their own). Never ship a final release against a Spring AI or Spring Boot pre-release: move `main` to Spring AI's `RC1` and release `-RC1`, then ship the final version after Spring AI GA. Only create an `N.N.x` maintenance branch from a previous release tag when that line needs a fix, and run the release workflow from that branch. A maintenance branch cut from a tag before `0.3.0` must cherry-pick the maintenance-branch `ci.yml` and `release.yml` changes in its first PR, and the GitHub `release` environment must allow `*.*.x` branches. On a branch cut from `0.4.0` or later, the first PR sets `japicmp.baseline` to the version of the tag it was cut from.

For version `X.Y.Z`:

1. Open a PR on the release branch (`main` or `N.N.x`) that names `X.Y.Z` in the `CHANGELOG.md` heading with the release date, in the install snippets of `README.md` and `docs/`, and in the compatibility table of `docs/getting-started.md`.
2. When that PR is merged and CI on the release branch is green for its commit, run the `Maven Central Release` workflow on that branch with the version, the full commit SHA and `upload` set to `true`. The developer publishes the validated deployment in Central Portal.
3. Push the tag `vX.Y.Z` on that commit and create a draft GitHub release from the changelog section (mark pre-release for `-RC*`). Publish the draft when Maven Central serves the version.
4. For a release from `main`, open a PR on `main` that sets the root `pom.xml` revision to the next minor `-SNAPSHOT` and `japicmp.baseline` to `X.Y.Z`, removes the japicmp excludes for the breaks that `X.Y.Z` shipped, adds an empty `## Unreleased` section to `CHANGELOG.md`, and records the released commit in the compatibility table. For a release from `N.N.x`, the follow-up PR on `main` only adds that release's changelog section and compatibility row.
