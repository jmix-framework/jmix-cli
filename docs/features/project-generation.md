# Project generation

`jmix` opens the command menu; select `new`, or run `jmix new` to start the wizard directly.
`jmix new <name> --non-interactive`
uses options and defaults without prompting. Run `jmix new --help` for the
complete option reference.

## Behavior to preserve

- Use `io.jmix.templates.studio:jmix-studio-templates`; do not maintain a second
  template format or forked templates. Template metadata controls available
  project types, visible parameters, and defaults.
- Resolve stable and unstable Jmix versions through the shared version helpers.
  Discover new releases from the selected repository's template metadata
  without requiring a CLI update. By default, select the newest stable version.
  The wizard offers the primary public repository, its backup, and a custom URL.
  Enter an HTTP or HTTPS base URL with a host and optional port and path. Supply
  the base URL without credentials, a query, or a fragment. The wizard and
  `--repository` validate the URL before contacting the repository.
  Changing repositories invalidates the current template catalog.
- Cache templates under `~/.jmix/templates/sha256-<hash>/`, using the SHA-256 of
  the repository URL with trailing slashes removed. The first request to each
  repository after upgrading from the old cache format requires network access.
  Reuse valid Maven metadata for 12 hours. If a version specified with
  `--jmix-version` or entered under **Other** is missing from a fresh list,
  check the repository once before reporting it as unknown.
  Replace cached metadata only after validating the response. If a refresh
  fails, warn that the version list may be stale and use the last valid copy.
  Metadata requests have a deadline for the complete response. JAR downloads
  stop if the response body stalls and are limited to 1 GiB.
  Validate JAR structure, entry sizes and checksums, and the presence of project
  templates before caching and on reuse. Download a replacement for a corrupt
  cached JAR. Refresh snapshots when online and keep the last valid copy when
  the refresh fails, including when offline.
- Evaluate `.globals` before rendering. Preserve Studio binding names and Groovy
  scriptlets in both paths and file contents. Copy excluded binary/static files
  unchanged, generate locale message files, and normalize the Gradle wrapper's
  line endings and executable permissions.
- Check the project name, base package, project ID, and locale codes before
  generating: they become file names, source code, and properties. The rules are
  the same for the `name` argument, `--package`, `--project-id`, `--locales`,
  manual input, and the package derived from the project name and template
  defaults. If the automatic package is invalid, supply `--package`.
  - Project name: 2 to 64 characters. The first is a letter, the others are
    letters, digits, dashes, or underscores. Java keywords are rejected.
  - Base package: up to 128 characters. Each segment must be a Java identifier
    using lowercase letters, digits, or underscores. Java keywords and the first
    segment `java` are rejected. A template with Kotlin sources also rejects
    Kotlin's hard keywords, such as `fun` or `object`.
  - Project ID: 2 to 7 letters and digits, a letter first. It can be empty if the
    template does not require it.
  - Locale code: 2 to 8 lowercase letters, then optionally a country after `_` or
    `-` (`pt_BR`, `es-419`) or a script after `-` (`zh-Hans`, `sr-Latn-RS`). A
    project for `zh-CN` gets the code `zh_CN`, because Jmix reads
    `messages_zh_CN.properties`. Other shapes are rejected: a Jmix application
    does not start with `EN` or `pt_br`, and it does not find the messages of
    `zh-hans`. The language is not compared with a list, so the CLI also takes a
    placeholder such as `zqloc`. Replace it before starting the application: Jmix
    itself accepts only languages of two or three letters. `--locales` skips empty
    entries and uses `en` if nothing is left; manual input rejects them.
  - Letters are `A-Z` and `a-z`. Studio's own pattern, `A-z`, also takes
    `[ \ ] ^ _` and a backtick.
  - Names reserved by Windows (`con`, `prn`, `aux`, `nul`, `com1` to `com9`, and
    `lpt1` to `lpt9`) are rejected on every system as a project name, a project
    ID, or a package segment, because a project can move to Windows later.
- Non-interactive output defaults to `./<name>`. The wizard asks before
  generating into a non-empty folder. Confirmation or `--force` allows
  overwriting files at matching paths. Choose another folder to keep the
  existing files. A file or symbolic link cannot be the output directory.
- Install selected [add-ons](add-ons.md) and the
  [Agent Toolkit](environment-and-toolkit.md) before optional Git setup.
  Git stages generated and Toolkit files according to its ignore rules in
  new or empty destinations outside an existing Git worktree. Generation
  skips Git setup for a non-empty destination and does not create a commit.
  Use `--no-git` to skip Git setup explicitly.
- Skip the Agent Toolkit when `--no-agents-toolkit` is passed or the wizard's
  setup entry is unchecked.
  Its failure produces a warning and does not discard the project.
- Report download progress through the callbacks in
  [Downloads.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/util/Downloads.kt): the
  template jar reports bytes against Content-Length, generation reports its
  phases (rendering, add-on resolution, Git).
- Finish by printing the equivalent `jmix new <name> --non-interactive ...`
  command under `CLI command:` (`nonInteractiveCommand`): the Jmix version is
  pinned, defaults such as
  `./<name>` and the public repository are omitted. Arguments are quoted for
  PowerShell on Windows and POSIX shells on macOS/Linux, including paths with
  spaces or apostrophes. Reusing separately saved premium credential names may
  require generating interactively and choosing **Save account credentials
  separately** again.

## Usage statistics

The CLI makes one JSON `POST` to `https://usage-stat.jmix.io/rest/event/open`
after each successful project creation, trial download and unpack, or browser
sign-in. The `ide` field identifies the action as `cli-new`, `cli-trial`, or
`cli-login`, respectively. Jmix Studio uses `plugin`.

Each request includes `eventDate` in UTC, the CLI version as `studioVersion`,
the OS name as `os`, and a randomly generated `studioId` stored in
`~/.jmix/telemetry/installation-id`. The `platformVersion` field carries the
selected Jmix version for project creation and the detected version for a trial
archive with a single known version. The CLI only reports numeric releases and
versions with suffixes such as `-RC1` or `-SNAPSHOT`. For project creation,
`addons` contains the selected public catalog IDs, such as `quartz`. The list
reflects selections made during generation. `addons` is empty for trial
downloads and sign-ins, and `databases` is always empty. The payload excludes
project names, paths, account details, and credentials.

The CLI attempts delivery once with a short timeout. Delivery failure leaves
the command result and output intact.

## Code

- [NewCommand.kt](../../src/main/kotlin/io/jmix/cli/command/NewCommand.kt) — workflow and options.
- [template](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/template) and
  [TemplateRepository.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/repo/TemplateRepository.kt) — discovery and cache.
- [ProjectRules.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/ProjectRules.kt) — defaults and checks of the settings.
- [ProjectGenerator.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/ProjectGenerator.kt) and
  [Bindings.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/Bindings.kt) — rendering and bindings.
- [GitSetup.kt](../../src/main/kotlin/io/jmix/cli/env/GitSetup.kt) — Git repository of the new project.
- [JmixVersions.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/util/JmixVersions.kt) — shared version logic.

## Verification

Run the generator, template, and repository tests relevant to the change, plus
the network-backed integration suite. Also build a generated project:

```shell
JMIX_CLI_IT=true ./gradlew test
SMOKE_DIR="$(mktemp -d)"
./run.sh new smoke-app --non-interactive --path "$SMOKE_DIR/smoke-app" --no-git
(cd "$SMOKE_DIR/smoke-app" && ./gradlew build -x test)
```

Use the generated wrapper, not a system Gradle installation. Include Java,
Kotlin, or add-on templates when the changed behavior affects them.

The templates can break without a commit here, so the
[Template Check](../../.github/workflows/template-check.yml) workflow renders all
of them from the latest published artifact every day. GitHub switches its
schedule off after 60 days without activity in the repository. The workflow can
also be started from the Actions tab.
