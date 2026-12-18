# Arkive cheatsheet

Shared reference for the Arkive skills. Everything here describes the **consumer's**
project (an app using the published `com.infinum.arkive` plugin), not the arkive repo
itself.

## What Arkive is

A Gradle plugin that generates a browsable web showcase ("catalogue") of an Android app's
Compose previews and XML views, recording snapshots on the JVM — no device or emulator.
It also generates the snapshot test itself; consumers never write one. Snapshots render
through one of two engines, chosen **per module — mandatorily** (see Engines below).

## Engines (choice is mandatory)

```kotlin
arkive {
    engine(Roborazzi) {                       // JDK 17+; real framework rendering via Robolectric
        device.set("w1280dp-h800dp-mdpi")     // optional: Robolectric qualifiers; default Pixel-6-class
    }
    // or: engine(Paparazzi)                  // JDK 21+ Gradle daemon; pixel-identical to Studio previews
}
```

- **No default** — a module without `engine(...)` fails the build with instructions. The
  `arkive.engine` Gradle property (`roborazzi`|`paparazzi`) overrides the DSL build-wide.
- **Roborazzi**: works on JDK 17 daemons; renders CMP `composeResources`; per-module
  device; ~1.8x slower per snapshot; one test per snapshot (failures name the component).
- **Paparazzi**: needs a JDK 21+ daemon; layoutlib = Studio-preview-identical pixels;
  faster; **cannot render CMP `composeResources`** — such previews are skipped. CMP
  modules using resources must use Roborazzi.
- Engine goldens are not interchangeable — switching re-records.

## Tasks (registered per Android variant)

| Task | What it does |
|---|---|
| `generateShowcase<Variant>` | Records all snapshots (via the engine's record task — `recordRoborazzi<Variant>` / `recordPaparazzi<Variant>`), builds the module's showcase JSON + images |
| `verifyShowcase<Variant>` | Verifies Arkive snapshots against retained goldens; fails the build with an aggregate report. Requires arkive **0.0.3+** and `snapshotRetention` BASE/ALL |
| `generateWebShowcase` | Root aggregate: collects every module's showcase and the web template into `<root>/build/generated/arkive/showcase/` |
| `serveWebShowcase` | Root: serves `<root>/build/generated/arkive/showcase/` at `http://localhost:8090/` until stopped (`--port` to change). Serves the last build, never regenerates — `generateWebShowcase serveWebShowcase` does both |

Recording runs on **debug** variants (the KSP processors are wired to `kspDebug` /
`kspTestDebug`). Recording is module-wide — one run re-records every component in the
module (minutes, not seconds).

On **KMP modules** there is exactly one variant, named `androidMain` — the tasks are
`generateShowcaseAndroidMain` / `verifyShowcaseAndroidMain` (see the KMP section below).

## Extension (per module)

```kotlin
arkive {
    engine(Roborazzi) { /* device.set("...") */ }  // MANDATORY — see Engines
    enableVariants.set(false)          // font/density/RTL variants in the catalogue (slower recording)
    enablePreviewParameters.set(true)  // expand @PreviewParameter values
    designFileKey.set("...")           // Figma file key — powers per-component Figma links
    snapshotRetention.set(SnapshotRetention.NONE)  // NONE (default) | BASE | ALL — what stays as goldens
    uiTree.set(true)                   // UI tree JSON next to every snapshot (default); false skips it
    multiModuleVariant.set("uatDebug") // REQUIRED when the module has flavors — the root
                                       // aggregate defaults to "debug", which doesn't exist
                                       // in a flavored module; wrong/missing value = module
                                       // silently absent from generateWebShowcase
}
```

## Annotations

- Plain `@Preview` composables are collected **by default** (including their own
  `name`/`group` arguments); opt out with `ksp { arg("skipPreviews", "true") }` for a
  fully-curated catalogue.
- `@ArkiveComposable(name, group, tags, skip, designNodeId, extraMetadata)` — **the
  recommended annotation** for anything staying in the catalogue: richer info than
  `@Preview` can carry, and problems are build errors while broken plain `@Preview`s are
  silently skipped. Same fields on `@ArkiveView` for XML layouts.
- Private functions are always dropped — raise previews to `internal`.
- Naming/grouping standard: `references/annotation-conventions.md` (used by
  `/arkive:annotate`).

## KMP / Compose Multiplatform

How Arkive works on a CMP module: **everything renders through the android target.**
The KSP processors run in the module's android compilation, which compiles `commonMain`
sources too — so common previews are collected, wrapped, and recorded on the
JVM exactly like android ones, and end up in the same catalogue. Nothing multiplatform
happens at recording time; `commonMain` only needs the annotations to *resolve* there,
which they do because `com.infinum.arkive:annotations` is published for all KMP targets.

What's collected from `commonMain`:

- Plain CMP `@Preview`s — both the current androidx FQN (from the multiplatform
  `ui-tooling-preview` artifact, CMP 1.11+) and the deprecated
  `org.jetbrains.compose.ui.tooling.preview.Preview`.
- `@ArkiveComposable` / parameterized previews with `@PreviewParameter` in either the
  androidx or the jetbrains namespace.
- Plus anything in `androidMain`, same as a plain android module.

Both KMP layouts are supported; requirements and differences vs a plain android module:

| Thing | Android | Classic KMP (`androidTarget()`) | New KMP plugin (`com.android.kotlin.multiplatform.library`) |
|---|---|---|---|
| Module plugins | `com.android.application`/`.library` | `kotlin.multiplatform` + `com.android.library` (any AGP 8+) | the KMP library plugin (AGP 9+) |
| KSP version | any recent | any recent (verified down to `2.2.0-2.0.2`) | **2.3.6+** (older KSP can't attach to this plugin) |
| Variants / tasks | per build variant | per build variant (`generateShowcaseDebug`, …); `multiModuleVariant` defaults to `debug` | single `androidMain` → `generateShowcaseAndroidMain`; `multiModuleVariant` defaults correctly |
| Unit tests live in | `src/test` | `src/androidUnitTest` | `src/androidHostTest` ("host tests"; need `isIncludeAndroidResources = true` in `withHostTestBuilder {}.configure { }`) |
| Golden directory | `src/test/snapshots` | `src/androidUnitTest/snapshots` | `src/androidHostTest/snapshots` |
| Android resources | on by default | on by default | the plugin force-enables `androidResources` (snapshot rendering needs the module's `R` class) |
| Empty-test-set placeholder | `src/test/java/` | `src/androidUnitTest/kotlin/` | `src/androidHostTest/kotlin/` |

**`@ArkiveComposable` in commonMain works on any Kotlin 2.0.21+ project** — the
annotations are deliberately built with the oldest supported Kotlin (klibs aren't
forward-compatible). On an even older Kotlin the plugin wires the annotations into
androidMain instead (with a warning). Plain `@Preview` in commonMain needs no Arkive
dependency and is collected regardless of Kotlin version.

## Output locations (consumer project)

| Thing | Path |
|---|---|
| Module showcase JSON | `<module>/build/generated/arkive/showcase/arkive-showcase.json` |
| Module snapshot images | `<module>/build/generated/arkive/showcase/images/` |
| Module UI trees | `<module>/build/generated/arkive/showcase/uitree/<shotId>.json` (one per snapshot — see "UI trees") |
| Aggregated site | `<root>/build/generated/arkive/showcase/` (serve with `./gradlew serveWebShowcase`; `file://` fails — the JSON is fetched) |
| Golden directory | `<module>/src/test/snapshots/images/` (only files prefixed `com.infinum.arkive_` belong to Arkive) |
| Verify failure deltas | Roborazzi: `<module>/build/outputs/roborazzi/*_compare.png`; Paparazzi: `<module>/build/paparazzi/failures/<variant>/` |

## Snapshot filename convention

- Roborazzi base: `com.infinum.arkive_ArkiveSnapshotTestGenerator_<componentId>.png`;
  Paparazzi additionally carries a `<testMethod>` segment before the id.
- Variant: same + `_<category>_<value>` suffix (e.g. `_font_1.5`, `_layoutDirection_LTR`,
  `_param-<parameterName>_<index>` for @PreviewParameter values)
- `<componentId>` = `<package>-<functionName>` lowercased and dash-joined (dashes can't
  appear in identifiers, so ids never collide and `_` marks only the id/variant
  boundaries).
- UI trees: `uitree/<shotId>.json` with `<shotId>` = `<componentId>` or
  `<componentId>_<category>_<value>` — no test-class prefix. Match trees to PNGs
  case-insensitively (Paparazzi lowercases PNG names).

## Showcase JSON shape (the parts skills use)

```
module { name, designFileKey?, items: [ { component: { id, name, group, designNodeId? },
                                          snapshotPath, uiTreePath?,
                                          variants: [ { category, variant, snapshotPath, uiTreePath? } ] } ] }
```

`designFileKey` (module-level) + `designNodeId` (per component) resolve to
`https://www.figma.com/design/<fileKey>/?node-id=<nodeId>`.

## UI trees (per-snapshot JSON)

Every snapshot (base, every variant, `@ArkiveView`) gets a tree, referenced by `uiTreePath`.
The path is null when `uiTree` is off, the walk failed for that shot, or the preview draws
nothing in the captured main window (dialog-only previews — dialogs and popups are not covered).

```json
{ "schemaVersion": 1, "id": "<shotId>", "density": 2.625, "size": [360, 48],
  "root": { "composable": "Row", "callers": ["PrimaryButton"], "source": "Buttons.kt:39",
            "bounds": [0, 0, 360, 48], "children": [ … ] } }
```

- `bounds` = `[x, y, w, h]` in **dp** from the snapshot's top-left, the node's outer box
  including its own padding (what the snapshot shows for that node); PNG
  `px = dp × (pngWidth / size[0])` — equal to `dp × density` unless the engine downscaled
  the image (Paparazzi caps the long side at 1000 px), so derive it from the PNG.
  Text sizes are sp. With `Modifier.padding(…)` placed before `.background(…)`, the outer
  box includes that outer padding, so sibling gaps computed from bounds can be smaller
  than the visible gaps — when they disagree, trust the visible pixels.
- `composable` = the innermost composable called from the module's own code that emitted
  the node; `source` = that call's `File.kt:line`; `callers` = the outer calls from the
  module's own code between a node and its nearest emitted ancestor, outermost first, so
  they sit on the outermost node a component emits — a screen's shared components appear
  here. Library-only nodes keep a name but carry no `source`. "Own code" is the recording
  module only: other modules' code (e.g. a `:designsystem` component's internals seen from
  a `:feature` preview) counts as library code — no `source`, often pruned; only the
  call site from the recording module keeps one. Views carry `view` (class) and `id`.
- Semantics, present only when set: `role`, `text`, `editableText`, `contentDescription`,
  `testTag`, `actions` (`click`, `longClick`, `scroll`, …), `state` (`enabled`,
  `selected`, `toggle`, `focused`).
- `textStyle` on text nodes: `fontSize`, `fontWeight`, `lineHeight`, `color`
  (`#RRGGBBAA`), `maxLines`, `overflow` (`true` = the text exceeded `maxLines` or was
  ellipsized; horizontal clipping of `softWrap = false` text is not detected).
- **Informational only**: never a golden, never verified, never in the golden directory,
  untouched by `snapshotRetention`. A visual match is still judged with the image.

## Failure semantics (important, counter-intuitive)

- **Recording never fails the build.** A preview that crashes is dropped from the
  showcase with an `Arkive: no snapshot recorded for component '<id>'` build-log warning.
  (The test-side `Arkive: skipping component <id>, snapshot failed: ...` line carries the
  crash message but is test-JVM stdout — Gradle only shows it with `--info`.) A crashed
  preview also has **no golden**, so verification never covers it either.
- **Verification** (`verifyShowcase`, arkive 0.0.3+) fails naming every mismatched
  component with a delta-image path: on Roborazzi each mismatch fails its own test
  (`snapshot[<componentId>]`); on Paparazzi one aggregate `AssertionError` lists them all.
  Missing goldens (new components) also fail.
- The generated test self-skips verification the retention policy has no goldens for, so a
  consumer's own plain `verifyRoborazzi`/`verifyPaparazzi` runs stay green regardless of
  Arkive's retention.

## snapshotRetention semantics

The showcase always receives every snapshot. Retention decides what *stays* in the golden
directory afterwards:

- `NONE` (default) — everything consumed; nothing verifiable.
- `BASE` — one golden per component; variants consumed. The recommended CI verification mode.
- `ALL` — everything stays. A real app went from 57 goldens to 725 with variants enabled —
  only choose ALL deliberately, ideally with Git LFS.

## Common gotchas

- `org.gradle.configureondemand=true` → the plugin must ALSO be applied to the **root**
  project or `generateWebShowcase` is never registered.
- The consumer module must apply the KSP plugin (`com.google.devtools.ksp`) — Arkive adds
  the KSP *dependencies* but does not apply the KSP plugin.
- **Empty test source set = zero snapshots, zero errors.** KSP skips a compilation with
  zero sources of its own; a module with no test sources never triggers the test
  processor, so the snapshot test is never generated. Fix: add an `ArkivePlaceholder.kt`
  containing just `internal object ArkivePlaceholder` — in `src/test/java` (android) or
  `src/androidHostTest/kotlin` (KMP).
- Private previews never reach the catalogue — raise them to `internal`.
- Arkive applies the selected engine's Gradle plugin itself, and never carries one on its
  own classpath: a Roborazzi/Paparazzi plugin the consumer already applies or declares
  (e.g. `apply false` in the root build) is used as-is, any version; otherwise Arkive
  resolves its tested version from the project's repositories (needs `mavenCentral()`);
  if that fails, the error names the plugin line to add.
- Latest published version: `https://repo1.maven.org/maven2/com/infinum/arkive/plugin/maven-metadata.xml`
  (`<latest>` element). Always pin a concrete version in the consumer's build.
