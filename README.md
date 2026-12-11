# Astro Component Preview (IntelliJ plugin)

A panel beside the editor showing a live preview of the Astro component you're editing in
[invites_web](https://github.com/beoneill/invites_web). Open `Envelope.astro` and the panel
shows the Envelope's examples; switch to `RsvpJump.astro` and it follows. Saving redraws it
within a second.

It uses IntelliJ's built-in browser (JCEF) to show the page the Astro dev server already
serves for each component, `http://localhost:8788/admin/components/<folder>/<Name>` (see
invites_web's README, "Live preview"). Nothing is rendered by the plugin itself, so the
preview is exactly what the browser will show.

## Using it

1. Download the zip: on GitHub, **Actions** › the latest green **build** run on `main` ›
   **plugin-zip** (it downloads as a zip holding the plugin's zip; unpack it once).
2. In IntelliJ: Settings › Plugins › ⚙ › **Install Plugin from Disk…**, pick
   `intellij-astro-preview-<version>.zip`, restart.
3. Open invites_web and the **Astro Preview** tool window on the right.

If the dev server isn't running, the panel says so and offers **Start Dev server**, which runs
invites_web's committed `Dev server` run configuration (`npm run dev`) and loads the preview
when it answers. Running the Docker stack (`docker compose up` in invites_infra) works too.

The toolbar:

| Button | Does |
| --- | --- |
| Follow Editor | On: the panel shows whichever component's file is open. Off: it stays put. |
| Width | Phone and desktop frames, or just one of them. |
| Reload | Loads the page again (after restarting the dev server, say). |
| Open in Browser | The same page in your normal browser. |
| Developer Tools | Chrome DevTools for the preview, for checking CSS. |
| Dev Server Address… | If the dev server isn't on `http://localhost:8788`. |

A file counts as a component's when it is `src/components/<folder>/<Name>.astro`, or that
component's `.examples.ts`, `.browser.ts` or `.browser.js`. A component without a
`<Name>.examples.ts` has no preview page; the panel says so.

## Developing

Open this repo in IntelliJ (it imports the Gradle build). The committed run configurations:

- **Run plugin in a test IDE** (`./gradlew runIde`): starts a second IntelliJ with the plugin
  installed; open invites_web in it.
- **Tests** (`./gradlew test`).
- **Build plugin zip** (`./gradlew buildPlugin`): writes `build/distributions/*.zip`.

Code, in `src/main/kotlin/com/confettifolk/preview/`:

- `ComponentPaths.kt`: from a file path to the component and its preview URL (no IntelliJ APIs,
  unit-tested).
- `PreviewPanel.kt`: the tool window: browser, toolbar, following the editor, dev server notice.
- `DevServer.kt`: asks whether the dev server answers.
- `PreviewToolWindowFactory.kt` and `src/main/resources/META-INF/plugin.xml`: registration.

It is built against IntelliJ 2026.1 (`platformVersion` in `gradle.properties`) with no upper
version limit, so new IntelliJ releases keep loading it. CI runs `verifyPlugin` against recent
releases; if one reports an API problem, fix it and bump `pluginVersion`. Bump `pluginVersion`
for every zip you install, so IntelliJ treats it as an update.

The width switch needs invites_web's component page to accept `?only=phone` / `?only=desktop`;
older versions of that page ignore it and show both. The panel also adds `?panel`, which
shows only the examples, without the page's own list and headings.
