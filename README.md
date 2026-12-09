# Arkive

[![As seen in Android Weekly #742](https://androidweekly.net/issues/issue-742/badge)](https://androidweekly.net/issues/issue-742)
[![Maven Central](https://img.shields.io/maven-central/v/com.infinum.arkive/arkive-plugin)](https://central.sonatype.com/artifact/com.infinum.arkive/arkive-plugin)
[![Quality checks](https://github.com/infinum/arkive/actions/workflows/quality_checks.yml/badge.svg?branch=main)](https://github.com/infinum/arkive/actions/workflows/quality_checks.yml)

Arkive turns your Compose previews and XML views into a browsable web catalogue of your
app's UI.

- **No test code.** Every `@Preview` you already have is collected automatically.
- **No device or emulator.** Snapshots are recorded on the JVM with
  [Roborazzi](https://github.com/takahirom/roborazzi) or
  [Paparazzi](https://github.com/cashapp/paparazzi).
- **A full catalogue UI.** Search, light/dark and skin toggles, font-scale, density and
  RTL variants, links to the Figma design, and an inspector showing each node's bounds,
  semantics and source line.
- **Free regression tests.** Keep the snapshots as goldens and verify them in CI.

## See it in action

https://github.com/user-attachments/assets/8134c6d3-88d0-4c5e-b7b4-badd36761f26

**Live demo:** the sample app's catalogue, deployed to
[GitHub Pages](https://infinum.github.io/arkive/) on every merge to `main`.

## Quick start

You need AGP 9, KSP, and a Gradle JDK of 17 or newer. The full matrix is under
[Requirements](#requirements).

### With your coding agent (recommended)

The repo ships agent skills (the open [SKILL.md standard](https://agentskills.io)) that
install Arkive in every module with previews, handle product flavors and the common silent
traps, and finish with the catalogue open in your browser.

Install the skills:

| Agent | Command |
|---|---|
| [Claude Code](https://claude.com/claude-code) | `/plugin marketplace add infinum/arkive`, then `/plugin install arkive@arkive` |
| [Codex](https://developers.openai.com/codex) | `codex plugin marketplace add infinum/arkive`, then inside Codex `/plugin install arkive@arkive` |
| Cursor, Gemini CLI, Copilot, any agent with [skills](https://skills.sh) | `npx skills add infinum/arkive` |

Then ask your agent to set up Arkive, or run the skill directly:

```
/arkive:setup
```

> With `npx skills add` the skills have no `/arkive:` prefix: use `/setup`, `/annotate`,
> `/find`, `/design-loop` and `/snapshot-testing`.

The other skills keep the catalogue useful as the app grows. See [Agent skills](#agent-skills).

### Manually

1. Apply the plugin to every Android module whose previews you want in the catalogue, and
   pick a snapshot engine:

   ```kotlin
   plugins {
       id("com.google.devtools.ksp") version "<ksp version>"
       id("com.infinum.arkive") version "<latest version>"   // see the Maven Central badge
   }

   arkive {
       engine(Roborazzi)   // required, there is no default. See "Choosing an engine".
   }
   ```

2. Apply it to the **root** project too. This registers the aggregate
   `generateWebShowcase` task, and is mandatory under `org.gradle.configureondemand`:

   ```kotlin
   // root build.gradle.kts
   plugins {
       id("com.infinum.arkive") version "<latest version>"
   }
   ```

3. Generate the catalogue:

   ```
   ./gradlew generateWebShowcase
   ```

4. Open `build/generated/arkive/showcase/index.html` in Android Studio with right-click →
   **Open In → Browser**. Double-clicking the file won't work: the catalogue fetches its
   data, which `file://` blocks. Any static file server works too.

You don't declare Roborazzi or Paparazzi yourself. Arkive applies the engine you picked,
and uses your own version if the build already has one (see
[Already using Roborazzi or Paparazzi?](#already-using-roborazzi-or-paparazzi)).

Two things that make a module record nothing:

- **Product flavors.** Set `multiModuleVariant` (for example `"uatDebug"`); it defaults to
  `"debug"`. See [Configuration](#configuration).
- **An empty test source set.** KSP skips compilations with no sources, and Arkive's
  generated test with them. Add an `internal object ArkivePlaceholder` to `src/test/java`.

`/arkive:setup` handles both for you.

## What ends up in the catalogue

- Every non-`private` `@Preview` composable, with its `name` and `group`. This is the
  zero-effort starting point.
- For components you want to keep in the catalogue, prefer `@ArkiveComposable`. It carries
  what `@Preview` can't (`tags`, `skip`, a Figma `designNodeId`, `extraMetadata`) and fails
  the build when it's invalid, while a broken plain preview is silently skipped.
- `@ArkiveView` does the same for XML layouts.

```kotlin
@ArkiveComposable(
    name = "Primary Button",
    group = "Buttons",
    tags = ["cta"],
    designNodeId = "123-456",
)
@Preview
@Composable
internal fun PrimaryButtonPreview() { ... }
```

A preview that fails to render is logged and skipped. It never breaks the build.

## Configuration

Everything lives in the `arkive { }` block, per module:

```kotlin
arkive {
    engine(Roborazzi) {                  // REQUIRED. Or: engine(Paparazzi)
        device.set("w1280dp-h800dp-mdpi") // Robolectric qualifiers (default: a Pixel-6-class phone)
        testApplication.set("com.example.ArkiveTestApplication") // see "App modules"
    }
    multiModuleVariant.set("uatDebug")   // REQUIRED with product flavors (default "debug")
    enableVariants.set(true)             // also record font-scale, density, RTL and light/dark (slower)
    previewTheme.set("com.example.ui.theme.AppTheme") // theme every snapshot renders in
    enablePreviewParameters.set(true)    // expand @PreviewParameter values (default true)
    designFileKey.set("AbC123")          // your Figma file key, enables per-component Figma links
    snapshotRetention.set(SnapshotRetention.NONE) // see "Snapshot testing"
    uiTree.set(true)                     // write UI trees (default true)
}
```

### Choosing an engine

Every module picks one engine. **Pick Roborazzi** unless you need snapshots pixel-identical
to Android Studio previews and your Gradle daemon runs on JDK 21+.

| | Roborazzi | Paparazzi |
|---|---|---|
| Gradle JDK | 17+ | 21+ (hard requirement) |
| Renderer | Robolectric: real framework code, very close to on-device | layoutlib: pixel-identical to Studio previews |
| Compose Multiplatform `composeResources` | Works | Previews using them are skipped ("Android context is not initialized") |
| Device size | Configurable per module (`device`) | Content size |
| Speed in our benchmark | ~93 ms per snapshot | ~52 ms per snapshot |
| Test reports | One test per snapshot | One aggregate report |

Engines are per module, so a CMP module on Roborazzi can sit next to an Android module on
Paparazzi. Goldens are not interchangeable between engines: switching means re-recording.
Everything else (tasks, retention, `verifyShowcase`, the catalogue) behaves the same.

The `arkive.engine` Gradle property overrides the DSL, which is handy for switching engines
for one run or pinning one org-wide:

```properties
# module or root gradle.properties, or -Parkive.engine=
arkive.engine=roborazzi   # or paparazzi
```

`-Parkive.engine=` switches every module in the run. To switch one module, set it in that
module's `gradle.properties`.

### Themes, dark mode and skins

With `enableVariants`, every component also records a light and a dark snapshot. Dark mode
flips the system night mode, so `isSystemInDarkTheme()` and `-night` resources follow it.
Previews already wrapped in `AppTheme(darkTheme = isSystemInDarkTheme())` go dark with no
changes. The catalogue's Light/Dark toggle switches every thumbnail at once.

`previewTheme` wraps every snapshot in your theme, for previews that don't apply one
themselves. It takes a top-level `@Composable` with a trailing content lambda, from this
module or a dependency. A Boolean parameter with "dark" in its name (`darkTheme`,
`isDarkMode`, …) is set by the light/dark variants; every other parameter needs a default
or an argument in the reference.

```kotlin
@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)
```

<details>
<summary><strong>Skins</strong>: several colorways of the same app</summary>

`previewThemes` takes named themes, in order. The first one is the default every snapshot
renders in. Each one records a light and a dark snapshot (`skin_<name>-light|dark`), and the
catalogue gets a skin picker. When the theme takes the skin as a parameter, pin it in the
reference. Arguments are passed verbatim, so values must be fully qualified:

```kotlin
arkive {
    previewThemes.put("forest", "com.example.AppTheme(brand = com.example.Brand.Forest)")
    previewThemes.put("sunset", "com.example.AppTheme(brand = com.example.Brand.Sunset)")
}
```

Previews that apply the theme themselves (`AppTheme { … }`) call it again with its
defaults, so default the skin parameter to the enclosing theme's value, the way `darkTheme`
defaults to `isSystemInDarkTheme()`:

```kotlin
val LocalBrand = staticCompositionLocalOf { Brand.Forest }

@Composable
fun AppTheme(brand: Brand = LocalBrand.current, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBrand provides brand) { /* MaterialTheme(…) */ }
}
```

When the skin is global state (preferences, a singleton), point each entry at a small
wrapper that sets it before composing and then applies the theme. Keep wrappers out of
release builds: `src/debug` on Android modules, `androidMain` (or a dedicated source set)
on Kotlin Multiplatform ones. The skin must be readable synchronously during composition.
Skins chosen at build time (product flavors) or applied outside Compose (XML themes,
`@ArkiveView`) aren't covered.

</details>

### App modules

Under Roborazzi, Robolectric starts the module's real `Application`. When that can't run in
a unit test (DI graphs, Firebase, SDK init), every snapshot fails. Give Arkive a plain one
that initializes only what previews need:

```kotlin
// src/test/.../ArkiveTestApplication.kt
class ArkiveTestApplication : Application()
```

```kotlin
arkive { engine(Roborazzi) { testApplication.set("com.example.ArkiveTestApplication") } }
```

### Kotlin Multiplatform

Arkive works on KMP modules that use the `com.android.kotlin.multiplatform.library` plugin
(the AGP 9 layout). Previews in `commonMain` (plain CMP `@Preview`s, `@ArkiveComposable`,
and `@PreviewParameter` from either the androidx or jetbrains namespace) are recorded
through the Android target. The module needs KSP 2.3.6+ and the host tests' Android
resources:

```kotlin
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("com.google.devtools.ksp") version "<2.3.6 or newer>"
    id("com.infinum.arkive") version "<latest version>"
}

kotlin {
    androidLibrary {
        namespace = "com.example.shared"
        compileSdk = 36
        minSdk = 24
        withHostTestBuilder {}.configure {
            isIncludeAndroidResources = true   // snapshots render in the host tests
        }
    }
}

arkive {
    engine(Roborazzi)   // Roborazzi if the module uses composeResources
}
```

- The host-test source set needs **at least one source file of its own**, for the same
  reason as on Android. Any real test works, or add an `internal object ArkivePlaceholder`
  to `src/androidHostTest/kotlin`.
- KMP modules have a single variant, `androidMain`: the tasks are
  `generateShowcaseAndroidMain` / `verifyShowcaseAndroidMain`, goldens live in
  `src/androidHostTest/snapshots`, and `multiModuleVariant` needs no configuration.
- `@ArkiveComposable` in `commonMain` needs Kotlin 2.3.21+. On older Kotlin, Arkive wires
  the annotations into `androidMain` instead and logs it. Plain `@Preview`s in `commonMain`
  work on any Kotlin.

See [`samples/sampleCmp`](samples/sampleCmp) for a complete working module.

## Snapshot testing

The catalogue always gets every recorded snapshot. `snapshotRetention` decides what *stays*
in the module's golden directory (`src/test/snapshots`, or `src/androidHostTest/snapshots`
on KMP) afterwards:

| Retention | What stays | Use it when |
|---|---|---|
| `NONE` (default) | Nothing; snapshots only feed the catalogue | You only want the catalogue |
| `BASE` | One golden per component | **Recommended for testing.** A small golden set you can commit |
| `ALL` | Every snapshot, variants included | You want to verify every variant (consider Git LFS) |

Set `snapshotRetention` to `BASE` (or `ALL`), record goldens with
`generateShowcase<Variant>`, commit them, then verify in CI:

```
./gradlew verifyShowcase<Variant>
```

`verifyShowcase` fails with **one report naming every mismatched component**, each with a
delta image and an accept command. Missing goldens (new components) fail too. When a change
is intentional, re-run `generateShowcase<Variant>` and commit the updated goldens.

Run it in its **own Gradle invocation**. For the whole invocation it narrows the module's
unit-test task to Arkive's generated test. Combined with `check`, `build`, `test`,
`generateShowcase<Variant>` or the engine's record task, the build fails fast and tells you
why. It can't detect the unit-test task itself (`test<Variant>UnitTest`, or
`testAndroidHostTest` on KMP): requested together with `verifyShowcase`, that task silently
runs only Arkive's test.

### Already using Roborazzi or Paparazzi?

Arkive works next to your existing snapshot tests and keeps your engine version:

- It uses the engine plugin your module already applies, or the one on your build
  classpath (for example declared with `apply false` in the root build). Otherwise it
  resolves the version it's tested against (Roborazzi 1.72.0, Paparazzi 2.0.0-alpha05)
  from your repositories. If that ever fails, the error shows the one line that declares
  the engine yourself.
- Your own tests, goldens and `record`/`verify` tasks keep working. Arkive only touches
  snapshots recorded by its own generated test.
- For Arkive's snapshots, use `verifyShowcase<Variant>` instead of the engine's verify task.
  The engine's plain verify task is still safe: Arkive's tests skip whatever the retention
  policy kept no goldens for.
- Engines don't mix within one module. If a module's own tests use Paparazzi, use
  `engine(Paparazzi)` there too.

## UI trees

Next to every snapshot Arkive writes a UI tree, `uitree/<shotId>.json`. It holds the layout
hierarchy, bounds in dp, semantics, text style (including whether text overflowed), and the
composable that emitted each node with its `File.kt:line`. In the catalogue, the detail
view's **Inspect** toggle (`I`) outlines the nodes on the snapshot. Agents read the files
directly; the `find` and `design-loop` skills rely on them.

Trees are informational only: never goldens, never verified, untouched by
`snapshotRetention`. Turn them off per module with `arkive { uiTree.set(false) }`.

<details>
<summary><strong>UI tree schema</strong></summary>

```json
{
  "schemaVersion": 1,
  "id": "com-example-ui-previewprimarybutton",
  "density": 2.625,
  "size": [166.86, 52.19],
  "root": {
    "composable": "Row",
    "callers": ["PrimaryButton"],
    "source": "Buttons.kt:39",
    "bounds": [0, 0, 166.86, 52.19],
    "children": [
      {
        "composable": "Text",
        "source": "Buttons.kt:53",
        "bounds": [56.38, 16.38, 82.29, 19.81],
        "text": "Start hike",
        "textStyle": { "fontSize": 16, "fontWeight": 700, "color": "#FFFFFFFF", "overflow": false }
      }
    ]
  }
}
```

- **Location**: each showcase item (and variant) in `arkive-showcase.json` carries a
  `uiTreePath`, relative to its module's showcase directory. It is absent when no tree was
  recorded.
- `schemaVersion` is `1`; `id` is the shot id; `density` is the device's px per dp; `size`
  is the snapshot's `[width, height]` in dp.
- `bounds` is `[x, y, width, height]` in **dp** from the snapshot's top-left: the node's
  *outer* box, including its own padding. PNG pixels: `px = dp × (pngWidth / size[0])`,
  which equals `dp × density` unless the engine downscaled the image (Paparazzi caps the
  long side at 1000 px). Text sizes are sp.
- `composable` is the innermost call from your module's code that emitted the node,
  `source` that call's `File.kt:line`, and `callers` your outer calls between the node and
  its nearest emitted ancestor (they sit on a component's outermost node). Only the
  recording module's own packages count: in a `:feature` + `:designsystem` setup, a
  design-system component called from a feature preview gets its call-site `source`, but
  its internals count as library code, with no `source` and often pruned.
- Hosted Views (`AndroidView`, `@ArkiveView`) carry `view` (class name) and `id` (resource
  entry name).
- Semantics, only when set: `role`, `text`, `editableText`, `contentDescription`,
  `testTag`, `actions`, and `state` (`enabled`, `selected`, `toggle`, `focused`).
- `textStyle` on text nodes: `fontSize`, `fontWeight`, `lineHeight`, `color`
  (`#RRGGBBAA`), `maxLines`, and `overflow`, true when the text exceeded `maxLines` or was
  ellipsized (horizontal clipping of `softWrap = false` text is not detected).
- Only the main window is covered. Dialogs and popups are not, and a dialog-only preview
  gets no tree.
- Arkive builds trees inside the composition, on the frame the engine draws, so they come
  out the same under Roborazzi and Paparazzi.

</details>

## Agent skills

| Skill | What it does |
|---|---|
| `/arkive:setup` | Installs the latest version (pinned), applies Arkive to every module with previews, configures flavors, fixes the common silent traps (private previews, empty test source sets), generates the first catalogue and opens it in your browser |
| `/arkive:annotate` | Adds or edits `@ArkiveComposable` / `@ArkiveView` with consistent naming, grouping and tags, so the catalogue sidebar stays clean as the team grows it |
| `/arkive:find` | The reuse gate: before building a "new" screen or component, searches the catalogue and source for an existing one, compares the candidates visually, and answers use it / extend it / build new |
| `/arkive:design-loop` | Implement → regenerate → compare each screen with its Figma frame (or your spec) → fix or stop and ask. Finds the right Figma node through `designNodeId` |
| `/arkive:snapshot-testing` | Turns the catalogue into a regression net: enables golden retention, records and verifies goldens, and diagnoses `verifyShowcase` failures |

## Requirements

- **AGP 9.x**, which itself needs Gradle 9.1+ and Kotlin 2.2.10+. The plugin is compiled
  against AGP 9.3.1. Projects still on AGP 8 should use Arkive 0.0.3.
- **Kotlin 2.2.10+** for Android/JVM modules. `@ArkiveComposable` in a KMP `commonMain`
  needs **Kotlin 2.3.21+** (see [Kotlin Multiplatform](#kotlin-multiplatform)).
- **Gradle JDK 17+** with Roborazzi, **21+** with Paparazzi.
- **KSP** in every module that uses Arkive (2.3.6+ on KMP modules).
- KMP modules must use the `com.android.kotlin.multiplatform.library` layout. AGP 9 rejects
  the classic `com.android.library` + `androidTarget()` layout; those projects should stay
  on Arkive 0.0.3.

## Development

The repo is **two Gradle builds**. The root build holds the published modules and is
deliberately pinned to an older toolchain: its Kotlin version sets the floor for consumers
reading the annotations klibs, which aren't forward-compatible. `samples/` is a standalone
build on a newer toolchain that simulates real consumers. The samples use the *published*
plugin, so publish to mavenLocal first:

```
./gradlew publishToMavenLocal          # in the repo root
cd samples && ./gradlew generateWebShowcase
```

Re-publish whenever you change plugin code the samples should pick up.

To try a local build in another project, add `mavenLocal()` to **both**
`pluginManagement.repositories` (plugin marker and jar) and
`dependencyResolutionManagement.repositories` (the runtime artifacts the plugin injects) in
its `settings.gradle(.kts)`.

## Contributing

See the [contributing guide](CONTRIBUTING.md) and our [code of conduct](CODE_OF_CONDUCT.md).
Report security vulnerabilities as described in the [security policy](SECURITY.md).

## License

Apache License 2.0. See [LICENSE](LICENSE).

## Credits

Maintained and sponsored by [Infinum](https://infinum.com).

<div align="center">
    <a href='https://infinum.com'>
    <picture>
        <source srcset="https://assets.infinum.com/brand/logo/static/white.svg" media="(prefers-color-scheme: dark)">
        <img src="https://assets.infinum.com/brand/logo/static/default.svg">
    </picture>
    </a>
</div>
