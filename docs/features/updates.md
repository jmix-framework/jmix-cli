# Updates

Installed CLI builds check for updates at startup, at most once every ten
minutes. A successful update restarts the requested command using the new image.
Source builds do not self-update. `jmix update` requests an immediate update.

## Behavior to preserve

- Skip startup updates with `--no-update`, `JMIX_CLI_NO_AUTO_UPDATE=1`, or a
  non-empty `CI` environment variable.
- Failed automatic checks report the problem and continue with the current
  version. Diagnostics go to stderr so piped stdout remains usable.
- `jmix update` shows a progress indicator naming the release host with byte
  counts while downloading; the startup check prints its phases as plain stderr lines.
- The checksum request has a deadline through the end of the response. An
  archive download stops if its response body stops making progress.
- Verify archive checksums and extraction paths and switch the launcher only to
  a complete installation. Preserve arguments and terminal input when restarting
  into an updated image.
- Use the same installation lock for manual updates, automatic updates, and
  version cleanup. Manual updates wait for the lock. Automatic updates and
  version cleanup skip that run when the lock is busy.
- Clean superseded CLI versions and unused template caches without deleting the
  active installation or artifacts still in use. Keep custom-repository caches
  isolated during cleanup as well as during download.
- Release archives are self-contained. Distribution layout, installer commands,
  release triggers, and platform checks are documented in
  [Distribution](../DISTRIBUTION.md).

## Code and verification

- [Main.kt](../../src/main/kotlin/io/jmix/cli/Main.kt) and
  [UpdateCommand.kt](../../src/main/kotlin/io/jmix/cli/command/UpdateCommand.kt) — startup and explicit updates.
- [update](../../src/main/kotlin/io/jmix/cli/update) — installation discovery, updates, and cleanup.

Run `./gradlew :test --tests 'io.jmix.cli.update.*'`. For image or installer changes,
follow the local distribution checks. Use local test assets and scratch install
directories; do not publish releases or create release tags during verification.
