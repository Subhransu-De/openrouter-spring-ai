# Project

A community library that implements OpenRouter as a native provider for Spring AI.

## Project priorities

- Prefer the smallest implementation that handles the required behavior.
- Preserve Spring AI model contracts while exposing OpenRouter APIs.
- Follow the [Spring AI](https://docs.spring.io/spring-ai/reference/), [Spring Boot](https://docs.spring.io/spring-boot/) and [Spring Framework](https://docs.spring.io/spring-framework/reference/) reference docs when you write code, and follow the standards they set.

## Note from the developer

I like ambitious ideas, simple systems, and software that feels obvious. Do not preserve complexity just because it already exists. Do not introduce machinery because it looks architecturally impressive. Understand the real constraint, then fight for the smallest model that makes the correct behavior unsurprising. Channel both "measure twice, cut once" and "YAGNI". Fight scope creep. Try to honor the developer's intent in both a minimal and realistic fashion.

## Philosophy

A developer should be able to move from any official Spring AI provider to this one and keep their code. So the Spring AI contract comes first: if we break it, nobody can use the library. Inside that contract, we give developers as much of OpenRouter as we can while keeping up with the Spring AI contract.

Every piece of a change belongs to one of three perspectives. Break a problem down until each piece has one, then solve the piece from there.

- **Spring AI contract**: what a Spring AI interface or type promises.
- **Provider convention**: what Spring AI leaves open and the official Spring AI providers all do the same way. When they disagree with each other, or OpenRouter needs something different from them, ask me. The official providers limitations should not reflect here.
- **OpenRouter**: what exists because OpenRouter has it. Follow the [OpenRouter API reference](https://openrouter.ai/docs/api_reference/overview).

The wire layer mirrors OpenRouter field for field. The model layer speaks Spring AI.

Before you add or change a supported type, read all three sources: Spring AI at the version in `pom.xml`, the matching class in the official Spring AI providers, and the current OpenRouter API reference. Say in the PR what you followed and where you differ on purpose.

This library stays fully compatible with the newest Spring AI release. The [Upgrade Notes](https://docs.spring.io/spring-ai/reference/upgrade-notes.html) list what each release adds.

## Project docs

- [`docs/`](docs/README.md) is the user guide: one page of code examples for each model.
- [`docs/development/glossary.md`](docs/development/glossary.md) holds the words we use for this project and the ones we avoid. It settles what a word means when you name a type, a property or a heading, and when you talk to me.
- [`docs/development/testing.md`](docs/development/testing.md) names the kinds of tests we have and how we decide to add, change or delete one.

## Quality gates

- A change is done when `mvn verify` passes. After changing production code, also run `mvn -Perrorprone -DskipTests compile` on JDK 25. After changing the build or anything under `config/`, also run `mvn -N -Pgate-its verify` on JDK 25.
- Fix a finding instead of suppressing it. A suppression names one check and gives the reason in a comment. Checkstyle rejects `@SuppressWarnings("all")`, `@SuppressWarnings("PMD")` and `NOPMD`.
- Run `mvn spring-javaformat:apply` to format Java sources.
- The projects under `config/gate-its` prove that the gates still fail. When you change a gate, update or add its project in the same PR.
- japicmp compares the supported types in `docs/api.md` with the `japicmp.baseline` release. Make a breaking change only on purpose: name it in `CHANGELOG.md` and add the one old signature, not the whole type, to the japicmp `excludes` in the root `pom.xml`. A new component on an `api.dto` record is not a break: exclude its old canonical constructor without a changelog entry. A new supported package or type also needs a japicmp `include` and a `.qodana/weaker-access.yaml` ignore scope (checked by `CoreArchitectureTests`).
- The Gradle build mirrors the compiler, Checkstyle, PMD, forbiddenapis and JaCoCo gates. Error Prone, SpotBugs, the enforcer, dependency analysis, modernizer, japicmp and the gate projects run in Maven only.

## Dependency updates

Dependabot pull requests squash-merge themselves once the required checks on `main` pass, major versions included. One with a failing check stays open. This needs:

- **Allow auto-merge** in the repository settings.
- Every CI job except `Test report comments`, and the CodeQL analysis, as a required check in the branch protection of `main`, with branches required to be up to date before merging. A job that is not required does not hold back a merge, so add new jobs there.
- A `DEPENDABOT_MERGE_TOKEN` Dependabot secret: a fine-grained personal access token for this repository only, with read and write access to Contents, Pull requests and Workflows. When it expires, the `Auto-merge Dependabot pull requests` workflow fails and the pull requests wait for a manual merge.

## Releases

Release only when the developer asks for a version. Pair minor and major upgrades of `spring-ai.version` and `spring-boot.version` in the same PR (compatible single-project patch bumps can land on their own). Never ship a final release against a Spring AI or Spring Boot pre-release: move `main` to Spring AI's `RC1` and release `-RC1`, then ship the final version after Spring AI GA. Only create an `N.N.x` maintenance branch from a previous release tag when that line needs a fix, and run the release workflow from that branch. A maintenance branch cut from a tag before `0.3.0` must cherry-pick the maintenance-branch `ci.yml` and `release.yml` changes in its first PR, and the GitHub `release` environment must allow `*.*.x` branches. On a branch cut from `0.4.0` or later, the first PR sets `japicmp.baseline` to the version of the tag it was cut from.

For version `X.Y.Z`:

1. Open a PR on the release branch (`main` or `N.N.x`) that names `X.Y.Z` in the `CHANGELOG.md` heading with the release date, in the install snippets of `README.md` and `docs/`, and in the compatibility table of `docs/getting-started.md`.
2. When that PR is merged and CI on the release branch is green for its commit, run the `Maven Central Release` workflow on that branch with the version, the full commit SHA and `upload` set to `true`. The developer publishes the validated deployment in Central Portal.
3. Push the tag `vX.Y.Z` on that commit and create a draft GitHub release from the changelog section (mark pre-release for `-RC*`). Publish the draft when Maven Central serves the version.
4. For a release from `main`, open a PR on `main` that sets the root `pom.xml` revision to the next minor `-SNAPSHOT` and `japicmp.baseline` to `X.Y.Z`, removes the japicmp excludes for the breaks that `X.Y.Z` shipped, adds an empty `## Unreleased` section to `CHANGELOG.md`, and records the released commit in the compatibility table. For a release from `N.N.x`, the follow-up PR on `main` only adds that release's changelog section and compatibility row.
