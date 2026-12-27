# intellij_astro_preview

An IntelliJ plugin that shows the Astro component open in the editor, live, beside the code. It is a
developer tool for `invites_web`, written in Kotlin. [README.md](README.md) covers installing it,
the toolbar and what each file does.

## Commands

```sh
./gradlew test            # the tests
./gradlew runIde          # a second IntelliJ with the plugin in it; open invites_web there
./gradlew buildPlugin     # build/distributions/*.zip
./gradlew verifyPlugin    # checks it against recent IntelliJ releases
```

These need Java 21 and download IntelliJ from JetBrains. Where that is blocked, as in a Claude cloud
session, push the branch and open a pull request: CI runs the tests, the build and the verifier.
Say that you haven't run it yourself.

Nothing is deployed. CI attaches the zip to each run as `plugin-zip`, to install by hand.

## Rules

- **Clean Code.** Small functions that do one job, names that say what they mean, no duplication,
  and comments that say why. Before handing over a pull request, review it against these rules
  and say what you found.
- **Tests with every change.** Keep logic out of the IntelliJ classes so it can be tested on its own,
  as `ComponentPaths.kt` does.
- **The plugin draws nothing itself.** It shows the page invites_web's dev server already serves, so
  the preview is what the browser shows. Change how a component looks there, not here.

## Traps

- **Bump `pluginVersion`** in `gradle.properties` with every change to the plugin, or IntelliJ doesn't
  see the new zip as an update.
- **It depends on invites_web's preview page:** the address
  `/admin/components/<folder>/<Name>/<n>`, `?only=`, `?panel`, and the `Dev server` run configuration.
  Change them in both repos, and keep the plugin working with the older page.
- **Kotlin language features stop at 2.2**, the version IntelliJ 2026.1 runs with, whatever the
  compiler's version. IntelliJ also ships its own standard library: don't bundle another.
- **No upper IntelliJ version is set**, on purpose, so new releases keep loading it.
