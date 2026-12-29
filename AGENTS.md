# Jmix CLI contributor guide

Jmix CLI is a Kotlin/JVM project generator using the same templates as Jmix
Studio. Start with [README.md](README.md) for usage and check the current code
and tests before changing behavior.

## Feature guides

Read the guide relevant to the change; update it when behavior changes.

| Feature                                                                   | Covers                                                               |
|---------------------------------------------------------------------------|----------------------------------------------------------------------|
| [Project generation](docs/features/project-generation.md)                 | Templates, repository cache, rendering, locales, Git                 |
| [Wizard](docs/features/wizard.md)                                         | Steps, navigation, terminal fallbacks, demo recording                |
| [Add-ons](docs/features/add-ons.md)                                       | Studio catalog, compatibility, selection, translations, installation |
| [Environment and Agent Toolkit](docs/features/environment-and-toolkit.md) | Development JDKs, project launching, AI agent setup, `agent-toolkit` |
| [Updates](docs/features/updates.md)                                       | Startup checks, self-update, cache cleanup                           |
| [Account and trial](docs/features/account-and-trial.md)                   | Sign-in, session file, trial download                                |

The CLI is the root Gradle project. Its production code is in
[src/main/kotlin/io/jmix/cli](src/main/kotlin/io/jmix/cli);
tests mirror it under [src/test/kotlin/io/jmix/cli](src/test/kotlin/io/jmix/cli).
[Main.kt](src/main/kotlin/io/jmix/cli/Main.kt) registers commands from
[command](src/main/kotlin/io/jmix/cli/command);
[NewCommand.kt](src/main/kotlin/io/jmix/cli/command/NewCommand.kt) coordinates generation.

The module [jmix-project-generator](jmix-project-generator/src/main/kotlin/io/jmix/generator)
makes the files of a project: templates, versions, defaults and checks, rendering,
and add-ons. Test helpers that both modules use are its
[test fixtures](jmix-project-generator/src/testFixtures/kotlin/io/jmix/generator).

## Working rules

- Preserve Studio-compatible templates, bindings, and generated projects.
- A feature goes into `jmix-project-generator` only when `jmix` and a server that
  makes projects both run it. What a server needs to call such a feature goes in
  too. The module starts no process, reads no environment variable and writes to
  no terminal.
- Keep wizard choices available through options or deterministic defaults.
  Support both raw terminals and numbered/line-input consoles.
- Keep caches isolated by source URL and validate downloads before using them.
- Use English and the existing Kotlin style. Prefer existing helpers and focused
  changes. Put dependency versions in [gradle/libs.versions.toml](gradle/libs.versions.toml);
  settings plugins are the exception.
- Keep expected failures concise and actionable, without Java stack traces.
- Update tests and the relevant feature guide for behavior changes; update
  README.md when usage changes.
- Preserve unrelated working-tree and staged changes. Keep generated projects,
  build output, IDE metadata, and local caches out of commits.
- Do not commit, push, rewrite history, publish artifacts, or create release tags
  unless requested. Never create release tags to test distribution.
  Pushing release-worthy commits to `main` can publish a release automatically;
  see [Distribution](docs/DISTRIBUTION.md), also for the type of a commit that
  changes `jmix-project-generator`.

## Verification

JDK 17+ launches Gradle; the build provisions its JDK 25 toolchain.

Run focused tests while developing, then the standard build for implementation
changes:

```shell
./gradlew :test --tests 'io.jmix.cli.command.NewCommandTest'
./gradlew :jmix-project-generator:test --tests 'io.jmix.generator.ProjectGeneratorTest'
./gradlew build
```

Name the module when you use `--tests`: without it, the filter also applies to
the other module and fails there.

Additional checks depend on the change:

| Change                                 | Required checks                                                                                   |
|----------------------------------------|---------------------------------------------------------------------------------------------------|
| Commands/options                       | `jmix --help`, `jmix new --help`, `jmix agent-toolkit --help`, and non-interactive use            |
| Templates, repository access, or generation | `JMIX_CLI_IT=true ./gradlew test` |
| Generation | Also generate and build a project as described in the feature guide |
| Wizard                                 | Real terminal and numbered/line-input fallback, including back and quit                           |
| Distribution/installers                | `./gradlew releaseBundle`, then `tests/test-install.sh` or `tests/test-install.ps1` on Windows    |
| Account/trial | `./gradlew :test --tests 'io.jmix.cli.account.*' --tests 'io.jmix.cli.trial.*' --tests 'io.jmix.cli.command.LoginCommandTest' --tests 'io.jmix.cli.command.LogoutCommandTest' --tests 'io.jmix.cli.command.TrialCommandTest'`; manual `jmix login` and `jmix trial` on a test account; release image includes `jdk.httpserver` |
| Documentation/demo                     | Check links and examples; validate and visually inspect the recording                             |

[CI](.github/workflows/ci.yml) runs on Linux, macOS, and Windows and builds a
generated project on Linux. Inspect the final diff and report what passed,
failed, or could not be checked.
