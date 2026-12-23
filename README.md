# Arkive

Arkive turns your Compose previews and XML views into a browsable web catalogue of your
app's UI — recorded on the JVM with [Roborazzi](https://github.com/takahirom/roborazzi)
(or optionally [Paparazzi](https://github.com/cashapp/paparazzi)), no device or emulator,
no test code to write.

## See it in action

https://github.com/user-attachments/assets/8134c6d3-88d0-4c5e-b7b4-badd36761f26


**Live demo:** the sample app's catalogue is deployed to
[GitHub Pages](https://infinum.github.io/arkive/) on every merge to `main`.

## Requirements

- **AGP 9** — the plugin is compiled against AGP 9.3.1 and targets the AGP 9.x line
  (which itself requires Gradle 9.1+ and Kotlin 2.2.10+). Projects still on AGP 8
  should use Arkive 0.0.3.
- **Kotlin 2.2.10 or newer** for plain Android/JVM consumers (AGP 9's own Kotlin
  floor). `@ArkiveComposable` in `commonMain` of a KMP module needs **Kotlin 2.3.21+**
  and only the targets Compose Multiplatform UI supports — otherwise the annotations
  wire into `androidMain` instead, and plain `@Preview` in `commonMain` still works.
- **Gradle JDK 17 or newer** with the Roborazzi engine; the Paparazzi engine needs a
  **JDK 21+** Gradle daemon (see [Engines](#engines)).
- **KSP** applied to every module using Arkive.
- Kotlin Multiplatform modules use the `com.android.kotlin.multiplatform.library`
  layout — see [Kotlin Multiplatform](#kotlin-multiplatform--compose-multiplatform).
  The classic `com.android.library` + `androidTarget()` layout is rejected by AGP 9
  itself; those modules should stay on Arkive 0.0.3.

## Install with AI skills (recommended)

The fastest way to adopt Arkive is to let your coding agent do it. This repo ships agent
skills (the open [SKILL.md standard](https://agentskills.io)) that install Arkive
correctly — right version, every module with previews, flavor-aware configuration — and
end with the catalogue open in your browser.

### [Claude Code](https://claude.com/claude-code)

```
/plugin marketplace add infinum/arkive
/plugin install arkive@arkive
```

### [Codex](https://developers.openai.com/codex)

```
codex plugin marketplace add infinum/arkive
```

then inside Codex:

```
/plugin install arkive@arkive
```

### Any other agent

Cursor, Gemini CLI, Copilot, … — one command, works with any agent that supports
[skills](https://skills.sh):

```
npx skills add infinum/arkive
```

### Run the setup

Whichever install option you chose, finish with this step: ask your agent to set up
Arkive, or call the skill directly:

```
/arkive:setup
```

> The `/arkive:` prefix comes from the plugin installs. With `npx skills add` the skills
> are unprefixed — call `/setup`, `/annotate`, `/find`, `/design-loop`,
> `/snapshot-testing` instead.

## The skills

| Skill | What it does |
|---|---|
| `/arkive:setup` | Installs the latest published version (pinned), applies Arkive to every module with previews, configures flavors, fixes the common silent traps (private previews, empty test source sets), generates the first catalogue, and opens it in your browser |
| `/arkive:annotate` | Adds or edits `@ArkiveComposable` / `@ArkiveView` following consistent naming, grouping, and tagging conventions — so the catalogue sidebar stays clean as the team grows it |
| `/arkive:find` | The reuse gate: before building a "new" screen or component, searches the catalogue and source for an existing implementation, visually compares the candidates, and answers use-it / extend-it / build-new |
| `/arkive:design-loop` | Implement → regenerate → visually compare each screen against its Figma frame (or your spec) → fix or stop-and-ask. Uses the `designNodeId` annotations to find the right Figma node automatically |
| `/arkive:snapshot-testing` | Turns the catalogue into a regression net: enables golden retention, records and verifies goldens, and diagnoses `verifyShowcase` failures |

## Manual installation

Apply the plugin to every Android module whose previews you want in the catalogue:

```kotlin
plugins {
    id("com.google.devtools.ksp") version "<ksp version>"   // required — Arkive runs on KSP
    id("com.infinum.arkive") version "<latest version>"
}
```

And to the **root** project (this registers the aggregate `generateWebShowcase` task —
mandatory if your build uses `org.gradle.configureondemand`):

```kotlin
// root build.gradle.kts
plugins {
    id("com.infinum.arkive") version "<latest version>"
}
```

An `arkive { engine(…) }` block per module is mandatory — the build fails until you
choose a snapshot engine (see [Engines](#engines)). You don't need to declare Roborazzi
or Paparazzi — Arkive applies the selected engine's plugin, and if your build already
has one, Arkive uses yours (see
[Already using Roborazzi or Paparazzi?](#already-using-roborazzi-or-paparazzi)).
Toolchain prerequisites are listed under [Requirements](#requirements).

### Kotlin Multiplatform / Compose Multiplatform

Arkive works on KMP modules using the **`com.android.kotlin.multiplatform.library`**
plugin (the AGP 9 layout). Previews in `commonMain` — plain CMP `@Preview`s,
`@ArkiveComposable`, and `@PreviewParameter` in either the androidx or jetbrains
namespace — are recorded through the android target, exactly like android ones. (The
classic `com.android.library` + `androidTarget()` layout is rejected by AGP 9 itself;
projects on that layout should stay on Arkive 0.0.3, which supports it on AGP 8.) The
module needs a couple of extra lines:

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
```

KMP modules have a single android variant named `androidMain`, so the tasks are
`generateShowcaseAndroidMain` / `verifyShowcaseAndroidMain`, goldens live in
`src/androidHostTest/snapshots`, and `multiModuleVariant` needs no configuration.
Arkive enables the library's android resources itself (snapshot rendering needs the
module's `R` class) and wires all KSP/test dependencies.

Two constraints:

- The unit-test source set needs at least **one source file of its own** — KSP skips
  empty compilations, and Arkive's generated snapshot test with them. Any real test
  works, or drop an `internal object ArkivePlaceholder` into
  `src/androidHostTest/kotlin` (new plugin) / `src/androidUnitTest/kotlin` (classic
  layout) — see `sampleCmp`.
- `@ArkiveComposable` in `commonMain` works on any **Kotlin 2.3.21+** project — klibs
  are not forward-compatible, so the floor is the Kotlin the annotations were built
  with. On an older Kotlin the plugin wires the annotations into `androidMain` instead
  and logs it; plain `@Preview`s in `commonMain` are still collected, since they need
  no Arkive dependency.
- The annotations are published for the targets Compose Multiplatform UI supports:
  Android/JVM, `js`, `wasmJs`, `iosArm64`, `iosSimulatorArm64` and `macosArm64`. A
  module that declares any other target (`iosX64` on Compose 1.10 or older, for
  example) gets them in `androidMain` instead, with the same warning and the same
  `@Preview` fallback.

See [`sampleCmp`](sampleCmp) for a complete working module.

Generate and view:

```
./gradlew generateWebShowcase
```

Then in Android Studio, right-click `build/generated/arkive/showcase/index.html` →
**Open In → Browser**. (The IDE serves it over its built-in web server; double-clicking
the file in Finder/Explorer won't work — the catalogue fetches its data, which `file://`
blocks. Any static file server works too.)

## Configuration

Everything lives in the `arkive { }` block, per module:

```kotlin
arkive {
    multiModuleVariant.set("uatDebug")   // which variant the root task builds for this module —
                                         // REQUIRED if the module has product flavors (defaults to "debug")
    enableVariants.set(true)             // also record font-scale / density / RTL / light-dark variants (slower)
    previewTheme.set("com.example.ui.theme.AppTheme") // theme every snapshot renders inside (see Themes)
    enablePreviewParameters.set(true)    // expand @PreviewParameter values (default true)
    designFileKey.set("AbC123")          // your Figma file key — enables per-component Figma links
    snapshotRetention.set(SnapshotRetention.NONE) // see Snapshot testing below
    incrementalRecording.set(true)       // re-record only what changed (default false)
    engine(Roborazzi) {                  // REQUIRED — every module picks its engine (see Engines)
        device.set("w1280dp-h800dp-mdpi") // the device snapshots render on, as Robolectric
                                          // qualifiers (default: a Pixel-6-class phone)
        testApplication.set("com.example.ArkiveTestApplication") // see "App modules" below
    }
    // or: engine(Paparazzi)             // requires a JDK 21+ Gradle daemon
}
```

### Engines

Arkive records snapshots through one of two engines, and **every module must choose one**
— there is no default, and the build fails with instructions until you pick. Selecting an
engine and configuring it is a single call, so options for an engine the module doesn't
run are unrepresentable:

```kotlin
arkive {
    engine(Roborazzi) { device.set("w1280dp-h800dp-mdpi") }
    // or: engine(Paparazzi)
}
```

The `arkive.engine` Gradle property (module or root `gradle.properties`, or
`-Parkive.engine=`) **overrides** the DSL — useful for flipping engines per-run or
pinning one org-wide without editing build files:

```properties
arkive.engine=roborazzi   # or paparazzi
```

#### Choose `Roborazzi` when…

- your **Gradle JDK is 17** (Studio's Gradle JDK setting; many organizations pin it) —
  Roborazzi is the only engine that works there;
- the module is **Compose Multiplatform and uses `composeResources`**
  (`stringResource`/`painterResource`) — Robolectric provides a real Android context, so
  CMP resources render; layoutlib cannot do this at all;
- you want per-module **device control**: snapshots render on a real (simulated) device —
  a Pixel-6-class phone unless configured, e.g. a 10" tablet `w1280dp-h800dp-mdpi` or a
  desktop-like `w1920dp-h1080dp-mdpi`. Components capture at content size, screens at
  device size;
- you want per-component test reporting (one test per snapshot) and flat memory use on
  modules of any size.

[Roborazzi](https://github.com/takahirom/roborazzi) renders with real framework code via
Robolectric — very close to on-device rendering, not pixel-identical to Studio previews.

#### Choose `Paparazzi` when…

- your **Gradle JDK is 21+** (hard requirement — Paparazzi ships Java 21 bytecode since
  2.0.0-alpha03; on an older daemon Arkive fails with a clear error);
- you want snapshots **pixel-identical to Android Studio previews** (layoutlib is the
  same renderer);
- recording speed matters most: ~52ms vs ~93ms per snapshot in our benchmark (identical
  content, Apple silicon).

**Paparazzi and Compose Multiplatform:** plain `commonMain` previews render fine, but any
preview that reads CMP resources (`stringResource`/`painterResource` from
`composeResources`) fails with "Android context is not initialized" and is skipped from
the catalogue — layoutlib has no real Android context and there is no workaround. If your
CMP module uses `composeResources`, choose Roborazzi for it. Engines are per module, so a
CMP module on Roborazzi can sit next to an android module on Paparazzi.

The engines' golden files are not interchangeable — switching engines means re-recording
(the catalogue regenerates itself; retained goldens re-record on the next
`generateShowcase` run). Everything else — tasks, retention, `verifyShowcase`, the
catalogue — behaves identically on both.

### Themes and dark mode

With `enableVariants`, every component also records a light and a dark snapshot
(`uiMode` variants). Dark mode flips the system night mode for the preview, so
`isSystemInDarkTheme()` and `-night` resources follow it — previews that already wrap
themselves in an `AppTheme(darkTheme = isSystemInDarkTheme())` go dark with no changes.
The catalogue's Light/Dark toggle switches every thumbnail at once.

`previewTheme` wraps every snapshot in your theme, for previews that don't apply one
themselves. It takes a top-level `@Composable` with a trailing content lambda, from this
module or a dependency. A Boolean parameter with "dark" in its name (`darkTheme`,
`isDarkMode`, …) is passed explicitly by the light/dark variants; every other parameter
needs a default or an argument in the reference.

```kotlin
@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)
```

**Skins.** For apps with several colorways, `previewThemes` takes named themes in order.
The first is the default every snapshot renders in; each one records a light and a dark
snapshot (`skin_<name>-light|dark`), and the catalogue gets a skin picker. When the theme
takes the skin as a parameter, pin it in the reference — named arguments, passed verbatim,
so values must be fully qualified:

```kotlin
arkive {
    previewThemes.put("forest", "com.example.AppTheme(brand = com.example.Brand.Forest)")
    previewThemes.put("sunset", "com.example.AppTheme(brand = com.example.Brand.Sunset)")
}
```

Previews that apply the theme themselves (`AppTheme { … }`) call it again with its
defaults, so default such a parameter to the enclosing theme's value — the way `darkTheme`
defaults to `isSystemInDarkTheme()`:

```kotlin
val LocalBrand = staticCompositionLocalOf { Brand.Forest }

@Composable
fun AppTheme(brand: Brand = LocalBrand.current, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBrand provides brand) { /* MaterialTheme(…) */ }
}
```

When the skin is global state (preferences, a singleton), point each entry at a small
wrapper that sets it before composing and then applies the theme — previews that apply the
theme themselves then follow it too. Keep wrappers out of release builds: `src/debug` on
Android modules, `androidMain` (or a dedicated source set) on Kotlin Multiplatform ones,
which have no build types. The skin must be readable synchronously during composition;
skins chosen at build time (product flavors) or applied outside Compose (XML themes,
`@ArkiveView`) aren't covered.

### App modules

Robolectric starts the module's real `Application` for Arkive's test. When that can't run
in a unit test (DI graphs, Firebase, SDK init), every snapshot fails — give Arkive a plain
one that initializes only what previews need:

```kotlin
// src/test/.../ArkiveTestApplication.kt
class ArkiveTestApplication : Application()
```

```kotlin
arkive { engine(Roborazzi) { testApplication.set("com.example.ArkiveTestApplication") } }
```

### What ends up in the catalogue

- Every non-`private` `@Preview` composable is collected automatically — including its
  `name` and `group`. That's the zero-effort starting point.
- For components that stay in the catalogue, prefer `@ArkiveComposable`: it carries what
  `@Preview` can't (`tags`, `skip`, a Figma `designNodeId`, `extraMetadata`) and is
  validated with build errors, while a broken plain preview is silently skipped.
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

One gotcha worth knowing: a module with an **empty test source set** records nothing (KSP
skips compilations with no sources). Add a tiny `internal object ArkivePlaceholder` in
`src/test/java` — `/arkive:setup` does this for you.

### UI trees

Next to every snapshot Arkive writes a UI tree — `uitree/<shotId>.json` beside `images/`
in the showcase. It holds the layout hierarchy, bounds in dp, semantics (text, content
descriptions, roles, actions, state), text style (size, weight, line height, color, and
whether it overflowed), and the composable that emitted each node with its `File.kt:line`.
The showcase's detail view has an **Inspect** toggle (`I`) that outlines nodes on the
snapshot, and agents read the files directly (the `find` and `design-loop` skills use them).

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
  `uiTreePath`, relative to its module's showcase directory; it is absent when no tree
  was captured.
- `schemaVersion` is `1`; `id` is the shot id; `density` is the device's px per dp; `size` is the snapshot's
  `[width, height]` in dp.
- `bounds` is `[x, y, width, height]` in **dp** from the snapshot's top-left — the node's
  *outer* box, including its own padding. PNG pixels: `px = dp × (pngWidth / size[0])`, which
  equals `dp × density` unless the engine downscaled the image (e.g. a Roborazzi
  `resizeScale` below 1; Arkive turns off Paparazzi's 1000 px cap). Text sizes are sp.
- `composable` is the innermost call from your module's code that emitted the node, `source`
  that call's `File.kt:line`, and `callers` your outer calls between the node and its nearest
  emitted ancestor (they sit on a component's outermost node). Only the recording module's
  own packages count: in a `:feature` + `:designsystem` setup, a design-system component
  called from a feature preview gets its call-site `source`, but its internals count as
  library code — no `source`, and often pruned.
- Hosted Views (`AndroidView`, `@ArkiveView`) carry `view` (class name) and `id` (resource
  entry name).
- Semantics, only when set: `role`, `text`, `editableText`, `contentDescription`, `testTag`,
  `actions`, and `state` (`enabled`, `selected`, `toggle`, `focused`).
- `textStyle` on text nodes: `fontSize`, `fontWeight`, `lineHeight`, `color` (`#RRGGBBAA`),
  `maxLines`, and `overflow` — true when the text exceeded `maxLines` or was ellipsized
  (horizontal clipping of `softWrap = false` text is not detected).
- Only the captured main window is covered: dialogs and popups are not, and a dialog-only
  preview gets no tree.

Trees are captured by Arkive's own runtime, inside the composition, on the frame the engine
draws — identically under Roborazzi and Paparazzi. They are informational only: never
goldens, never verified, untouched by `snapshotRetention`. Turn them off per module:

```kotlin
arkive {
    uiTree.set(false)
}
```

### Incremental recording

On a big module, recording every preview takes a while. With incremental recording on,
`generateShowcase<Variant>` re-records only the components whose code changed since the
last successful recording and keeps the rest of the previous showcase:

```kotlin
arkive {
    incrementalRecording.set(true)   // default false
}
```

It needs `uiTree` (on by default): each UI tree lists the module's source files the
component rendered, both the files of the composables it ran and the files they were
called from.

Before any other task of the build runs, Arkive hashes:

- every file in the module dir, except its build dir, its golden dir, hidden dirs and the
  dirs of other projects inside it;
- every file of each project the module's unit tests depend on, directly or not, and of
  each project the module declares in any other configuration (`ksp(project(…))`,
  `compileOnly(project(…))`, compiler plugins), with the projects those declare, except
  their build dirs, Arkive golden dirs, hidden dirs and the projects inside them;
- the build logic: every `*.gradle`, `*.gradle.kts`, `*.toml` and `*.properties` file in
  the root dir and in every parent project's dir, everything under `gradle/` except the
  wrapper jar, and `buildSrc`, `build-logic` and every included build, except their build
  and hidden dirs.

After compilation it also hashes the content of the unit tests' classpath (libraries and
other projects' outputs).

When the only changed files are the module's own `.kt` files whose non-private top-level
declarations are all plain `@Composable` functions (outside the root package), it
re-records the components whose trees list those files, and keeps the rest. New previews,
`@ArkiveView`s and components without a tree are always recorded.

It records everything when:

- there is no previous state (the first run, or after `clean`);
- the configuration changed: variant, engine, device, test application, themes,
  `enableVariants`, `enablePreviewParameters`, `snapshotRetention` or the Arkive version;
- a tracked file was added;
- such a `.kt` file changed the shape of its composables: a new or removed function, or a
  changed name, parameter, receiver or return type (a call in another file may now pick a
  different overload). Context parameters are not compared yet: after changing one, force
  a full recording (below);
- any other tracked file changed or was removed, such as a theme file with
  `val Primary = Color(…)`, a resource, a build script, a file in another project or a
  library;
- `check`, `build` or `test` of the recording module run in the same invocation;
- more than one variant of the module is recorded in the same invocation;
- `uiTree` is off (it warns).

With `snapshotRetention` `BASE` or `ALL`, a component whose base golden is missing from the
golden directory is always recorded, so `verifyShowcase<Variant>` has every base golden it
needs. So is a component whose golden differs from its image in the previous showcase, for
example after a standalone `record…` run of an edit you later reverted. Missing variant
goldens are not checked: if you delete one under `ALL`, force a full recording (below) to
restore it.

Each run logs what it decided, e.g.
`Arkive: incremental recording — 31 component(s) kept, re-recording the rest`.
`verifyShowcase<Variant>` always verifies everything.

To force a full recording now, delete `build/arkive/incremental/` and re-run the
variant's test task (`testAndroidHostTest` on KMP modules):

```
rm -rf <module>/build/arkive/incremental
./gradlew :<module>:test<Variant>UnitTest --rerun :<module>:generateShowcase<Variant>
```

Deleting the directory alone only makes the next recording that actually runs a full one.
If nothing changed since the last run, Gradle skips the test task and keeps the current
showcase, which is already up to date.

Because every task of every project waits for that hashing step, an edit saved during the
build is either hashed and rendered, or seen as changed next time.
Three cases stay outside that guarantee; after an edit to one of them during a build, force
a full recording as shown above:

- `buildSrc`, `build-logic` and included builds: they are separate builds whose tasks
  Arkive can't order (plugin builds even run before any task), so an edit saved there
  during the build can count as recorded;
- build scripts, settings files, `gradle.properties` and version catalogs: Gradle reads
  them before any task runs, so an edit saved after Gradle read it but before Arkive
  hashed it is hashed in its new form while the build still uses the old one, and the next
  run can keep snapshots rendered with the old configuration;
- project dependencies a plugin adds lazily (`withDependencies`) or through dependency
  substitution, when they are not on the unit tests' classpath: they are not tracked.

## Snapshot testing

The catalogue always receives every recorded snapshot. `snapshotRetention` controls what
*stays* in the `src/test/snapshots` golden directory afterwards:

- `NONE` (default) — snapshots are consumed by the catalogue; nothing to verify.
- `BASE` — one golden per component stays. The recommended mode: a small golden set can
  live in the repo without committing every font/density/RTL variant.
- `ALL` — everything stays; consider Git LFS.

Record goldens with `generateShowcase<Variant>`, commit them, then verify in CI:

```
./gradlew verifyShowcase<Variant>
```

`verifyShowcase` fails the build with **one aggregate report naming every mismatched
component**, each with a delta image and an accept command. Missing goldens (new
components) fail too. With retention `NONE` it fails fast — there's nothing to verify.
When a change is intentional: re-run `generateShowcase<Variant>` and commit the updated
goldens.

Run it in its **own Gradle invocation**: the scoping narrows the module's shared
unit-test task to Arkive's generated class for the whole invocation, so it cannot be
combined with `check`, `build`, `generateShowcase<Variant>`, or anything else that runs
those tests — the build fails fast with an explanation if it is.

### Already using Roborazzi or Paparazzi?

Arkive coexists with an existing snapshot-testing setup and keeps your engine version.
It never ships an engine plugin on its own classpath; for the selected engine it:

- uses the plugin your module already applies, or the one on your build classpath
  (e.g. declared `apply false` in the root build) — your version wins;
- otherwise resolves it itself — Roborazzi 1.72.0 / Paparazzi 2.0.0-alpha05, the
  versions Arkive is tested against — from your project's repositories (needs
  `mavenCentral()`, which Android builds already have). If that ever fails, the error
  shows the one line that declares the engine yourself.

On Roborazzi, Arkive also adds the 1.72.0 test runtime, so Gradle resolves your module's
Roborazzi runtime to the newer of yours and Arkive's. Beyond that:

- Your own tests, goldens, and `recordRoborazzi`/`verifyRoborazzi` (or
  `recordPaparazzi`/`verifyPaparazzi`) workflows keep working unchanged. Arkive only ever
  touches snapshot files recorded by its own generated test class.
- For Arkive's snapshots, use `verifyShowcase<Variant>` instead of the engine's verify
  task — it scopes the run to Arkive's test class and respects the retention policy.
- Running the engine's plain verify task is still safe: Arkive's generated tests
  self-skip whatever the retention policy kept no goldens for.
- If you use Paparazzi for your own tests, note the engines don't mix in one module —
  set `arkive.engine=paparazzi` there.

Recording is deliberately resilient: a preview that fails to render is logged and skipped
— it never breaks the build, and it's excluded from verification (it has no golden).

## Development

The repo is **two Gradle builds**: the root build holds the published modules and is
deliberately pinned to the *oldest supported toolchain* (its Kotlin is what makes the
annotations klibs readable by every Kotlin 2.0+ consumer — klibs are not
forward-compatible); the samples live in `samples/`, a standalone build on the *newest*
toolchain, simulating real consumers. The samples consume the *published* plugin, so
bootstrap mavenLocal first:

```
./gradlew publishToMavenLocal          # in the repo root
cd samples && ./gradlew generateWebShowcase
```

Re-run the bootstrap whenever you change plugin code the samples should pick up.

Consuming a locally published build from another project additionally needs
`mavenLocal()` in the consumer's `settings.gradle(.kts)` — in **both**
`pluginManagement.repositories` (plugin marker + jar) and
`dependencyResolutionManagement.repositories` (the runtime artifacts the plugin injects).

## Contributing

We believe that the community can help us improve and build a better product.
Please refer to our [contributing guide](CONTRIBUTING.md) to learn about the types of
contributions we accept and the process for submitting them.

To ensure that our community remains respectful and professional, we defined a
[code of conduct](CODE_OF_CONDUCT.md) that we expect all contributors to follow.

For reporting security vulnerabilities, please refer to our
[security policy](SECURITY.md).

We appreciate your interest and look forward to your contributions.

## License

```text
Copyright 2026 Infinum

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

## Credits

Maintained and sponsored by [Infinum](https://infinum.com).

<div align="center">
    <a href='https://infinum.com'>
    <picture>
        <source srcset="https://infinum.com/brand/logo/static/white.svg" media="(prefers-color-scheme: dark)">
        <img src="https://infinum.com/brand/logo/static/default.svg">
    </picture>
    </a>
</div>
