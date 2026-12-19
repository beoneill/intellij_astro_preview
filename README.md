# Astro Component Preview (IntelliJ plugin)

A panel beside the editor showing the Astro component you're editing in
[invites_web](https://github.com/beoneill/invites_web), on its own. Open `Envelope.astro` and
the panel shows the Envelope; switch to `RsvpJump.astro` and it follows. As you type, the panel
saves the file and the dev server redraws the component, usually within a second.

It uses IntelliJ's built-in browser (JCEF) to show the page the Astro dev server already
serves for each example, `http://localhost:8788/admin/components/<folder>/<Name>/<n>` (see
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
| Example | Which example to show on its own (the first, to start with), or all of them. |
| Width (All Examples) | With all examples showing: phone and desktop frames, or just one. |
| Open Examples Beside | On (the default): opening a component's `.astro` file also opens its `.examples.ts` in the split to the right of it (a new split if there's none), unless it's already open somewhere. Only when the file is first opened, never when switching tabs. Focus stays on the `.astro`. Also in the editor's right-click menu and Tools, for a one-off. |
| Box Model | Off by default. While on, hovering an element shades its margin (orange), border (yellow), padding (green) and content (blue), as Chrome's inspector does, with a label giving its size and spacing. Works in the All examples view too. |
| Save as You Type | On (the default): files under `src/` are saved 0.3 s after you stop typing, so the preview updates straight away. Off: it updates when IntelliJ saves. |
| Page Parameters… | For a page with `[params]` in its route: the values to fill them with. |
| Reload | Loads the page again (after restarting the dev server, say). |
| Open in Browser | The same page in your normal browser. |
| Developer Tools | Chrome DevTools for the preview, for checking CSS. |
| Dev Server Address… | If the dev server isn't on `http://localhost:8788`. |

**Pages too.** Open a page under `src/pages/` (`index.astro`, `design/[eventId]/invite.astro`…)
and the panel shows that page from the dev server. A route with parameters asks once for each
value (an event ID, say) and remembers it; **Page Parameters…** changes them. Endpoints
(`.ts`) and files Astro ignores (`_name`) are skipped. Any other file, such as a layout or a
script, leaves the panel showing what it was showing.

A file counts as a component's when it is `src/components/<folder>/<Name>.astro`, or that
component's `.examples.ts`, `.browser.ts` or `.browser.js`. A component without a
`<Name>.examples.ts` has no preview page; the panel says so instead of showing the last one.

One example alone is the quickest view: one page for the dev server to draw, filling the panel's
width. All examples draw each one twice (phone and desktop) unless Width says otherwise.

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
