# Incremental Snapshot Recording Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `generateShowcase<Variant>` re-records only the components whose code changed since the last successful recording, and merges them into the existing showcase.

**Architecture:** Each successful run saves a fingerprint (content hash per input file) plus, per component, the source files its UI trees say it rendered. The next run hashes again: changed files that trees can attribute re-shoot only the components that rendered them; any other change re-shoots everything. A new `selectShots<Variant>` task writes a **skip list** (component ids that are safe to keep), the generated shooter skips those ids, and `GenerateShowcaseTask` keeps their previous items. Anything unknown is shot, so mistakes cost time, never correctness.

**Tech Stack:** Kotlin, Gradle plugin API, KSP, KotlinPoet, kotlinx-serialization, JUnit 4.

**Spec:** No separate spec file. The design was agreed in a session on 2026-12-08 and is captured under "Design decisions" below. Read it before any task.

## Design decisions

1. **Fingerprint, not git.** SHA-256 of every input file's content at record time. A commit sha misses uncommitted edits that were recorded and then reverted.
2. **Attributable vs. not.** A changed file is *attributable* only if it is a `.kt` file whose base name is in KSP's `attributableFileNames` (Task 3). A file qualifies when every non-private top-level declaration in it is a non-`inline`, non-`@ReadOnlyComposable` `@Composable fun`. Why: a public `val Primary = Color(…)` or a `@ReadOnlyComposable` getter is used without creating a slot-table group, so no tree records its file. A file mixing such declarations with composables would otherwise re-shoot only part of its users.
3. **Selection rule.** Re-shoot everything (`ALL`) when there is no previous state, the config string differs, or any changed or removed path is not attributable. Otherwise skip every component in the previous state whose file set doesn't intersect the changed file base names.
4. **Skip list, not shoot list.** Ids missing from the skip list (new previews, components without trees, `@ArkiveView`s) are always shot.
5. **Trees record every app file.** `UiTree.files` = the base names of every slot group's `sourceFile` whose package is an app package, collected over **all** groups, not only those on node chains.
6. **Record only.** The skip list applies only when `generateShowcase<Variant>` is in the task graph and `check`/`build`/`test` are not. The shooter ignores it in verify mode.
7. **Merge.** For a skipped id, keep the previous item if one exists, even when a stale golden was grabbed. For any other id, use only the fresh item. Drop ids no longer in the KSP metadata.
8. **State is written last**, only after the showcase has been written. A crashed recording therefore can't mark files as recorded.
9. **One state per module** (the showcase output dir is shared by all variants). The variant is part of the config string, so switching variants forces `ALL`.

## Global Constraints

- Opt-in: `arkive { incrementalRecording.set(true) }`, convention `false`. It only takes effect when `uiTree` is `true`; otherwise warn once and record everything.
- JDK 17 bytecode, explicit API mode, Kotlin 2.2 language floor: no change to any module's toolchain blocks.
- `:plugin` gains no new dependency. JSON parsing goes through `:metadata`.
- `composeUtils` stays dependency-free of `:metadata` (Android runtime lib). The skip list is a plain text file, one id per line.
- State lives in `build/arkive/incremental/`: `state.json`, `pending.json`, `skip.txt`. Never under the golden dir, and never in the showcase output (it gets deployed).
- System property name: `arkive.selection.skip` (absolute path to `skip.txt`).
- `detekt` zero issues. Run `./gradlew updateKotlinAbi` after Task 1 and commit `metadata/api/metadata.api` (internal contract, so not a breaking change).
- After changing processor/composeUtils/plugin code: `./gradlew publishToMavenLocal` before any samples run.

## Review Focus

1. **Shared non-composable code edited** (`Colors.kt` with `val Primary`). Expect `ALL`. Pinned in Task 3 (`publicValMakesFileUnattributable`) and Task 5 (`unattributableChangeSelectsAll`).
2. **`check generateShowcaseDebug` in one invocation.** Expect a full recording and the consumer's own tests not skipped. Pinned in Task 6, step 6 (sample run).
3. **Retention BASE with skipped components** (a stale base golden is grabbed again, variant goldens are gone). Expect the previous item with its variants. Pinned in Task 7 (`skippedIdKeepsPreviousItemEvenWhenFreshExists`).
4. **Showcase output deleted by hand while state survives.** Expect no silent hole: missing items get recorded on the next run. Pinned in Task 7 (`skippedIdWithoutPreviousItemInvalidatesState`).
5. **Variant switch** (`generateShowcaseDebug`, then `generateShowcaseUatDebug`). Expect `ALL`. Pinned in Task 5 (`configChangeSelectsAll`).

---

### Task 1: Metadata models for incremental state

**Files:**
- Create: `metadata/src/main/java/com/infinum/arkive/metadata/model/Incremental.kt`
- Modify: `metadata/src/main/java/com/infinum/arkive/metadata/JsonUtils.kt`
- Test: `metadata/src/test/java/com/infinum/arkive/metadata/IncrementalJsonTest.kt`
- Update: `metadata/api/metadata.api` (via `updateKotlinAbi`)

**Interfaces:**
- Produces:
  - `@Serializable public data class SourceFiles(@SerialName("attributableFileNames") val attributableFileNames: List<String>)`
  - `@Serializable public data class IncrementalState(@SerialName("config") val config: String, @SerialName("fingerprint") val fingerprint: Map<String, String>, @SerialName("componentFiles") val componentFiles: Map<String, List<String>>)`
  - `public fun uiTreeFiles(treeJson: String): List<String>?`: the tree's `files` array, or `null` when the key is missing. Uses a private `Json { ignoreUnknownKeys = true }`; the shared `json` is unchanged.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun stateRoundTrips() {
    val state = IncrementalState("cfg", mapOf("src/main/A.kt" to "ab"), mapOf("com-app-card" to listOf("Card.kt")))
    assertEquals(state, fromJson<IncrementalState>(toJson(state)))
}
@Test fun treeFilesAreRead() =
    assertEquals(listOf("Card.kt", "Theme.kt"), uiTreeFiles("""{"schemaVersion":1,"id":"x","files":["Card.kt","Theme.kt"],"root":{}}"""))
@Test fun treeWithoutFilesIsNull() = assertNull(uiTreeFiles("""{"schemaVersion":1,"id":"x"}"""))
```

- [ ] **Step 2: Run** `./gradlew :metadata:test --tests '*IncrementalJsonTest'`. Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement** the models and `uiTreeFiles` as above.
- [ ] **Step 4: Run** the same command. Expected: PASS. Then `./gradlew updateKotlinAbi :metadata:build`. Expected: BUILD SUCCESSFUL, `metadata.api` diff shows only the additions.
- [ ] **Step 5: Commit** `feat(metadata): add incremental recording state models`.

### Task 2: UI trees record every app source file

**Files:**
- Modify: `composeUtils/src/main/java/com/infinum/arkive/composeutils/uitree/ComposableAttribution.kt` (new function next to `attribute`)
- Modify: `composeUtils/src/main/java/com/infinum/arkive/composeutils/uitree/UiTreeModel.kt:54-64` (`UiTree`)
- Modify: `composeUtils/src/main/java/com/infinum/arkive/composeutils/uitree/UiTreeJson.kt:29-35` (`UiTree.toJsonMap`)
- Modify: `composeUtils/src/main/java/com/infinum/arkive/composeutils/uitree/ComposeUiTreeWalker.kt:63-69`
- Test: `ComposableAttributionTest.kt`, `UiTreeJsonTest.kt` (same package)

**Interfaces:**
- Produces: `ComposableAttribution.appFiles(roots: List<SlotGroup>, appPackages: AppPackages): Set<String>`. `UiTree` gains `val files: List<String> = emptyList()` (last constructor param, so existing call sites compile). JSON key `"files"` (sorted) is written after `"height"` and omitted when empty, like the other empty fields. `SCHEMA_VERSION` stays `1` (additive).

- [ ] **Step 1: Write the failing tests** (reuse the file's `app`/`lib`/`node` helpers, adding an `app(name, line, file, …)` overload that takes a file name)

```kotlin
@Test fun appFilesCoverGroupsThatEmitNoNode() {
    val tree = lib("Preview", app("Screen", 1, "Screen.kt", app("rememberState", 2, "State.kt"), app("Row", 3, "Buttons.kt", node("row"))))
    assertEquals(setOf("Screen.kt", "State.kt", "Buttons.kt"), ComposableAttribution.appFiles(listOf(tree), app))
}
@Test fun appFilesExcludeLibraryFiles() =
    assertEquals(emptySet<String>(), ComposableAttribution.appFiles(listOf(lib("Layout", node("x"))), app))
```
In `UiTreeJsonTest`: `writesFilesSorted`. A tree with `files = listOf("B.kt", "A.kt")` writes `"files": ["A.kt", "B.kt"]`, and `omitsNullAndEmptyFields` still has no `"files"` key.

- [ ] **Step 2: Run** `./gradlew :composeUtils:testDebugUnitTest --tests '*ComposableAttributionTest' --tests '*UiTreeJsonTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `appFiles` as a plain recursive walk over every group: add `location.sourceFile` when `location.packageHash in appPackages`. Set `files = ComposableAttribution.appFiles(slotRoots, appPackages).sorted()` in `ComposeUiTreeWalker.walk`. `ViewUiTreeWalker` keeps the default.
- [ ] **Step 4: Run** the same command. Expected: PASS. Then run `python3 .github/scripts/check_uitree.py --help` (or read it) to confirm an extra key doesn't break it, and adjust the script if it rejects unknown keys.
- [ ] **Step 5: Commit** `feat(uitree): record every app source file a shot rendered`.

### Task 3: KSP reports which files are attributable

**Files:**
- Create: `processor/src/main/java/com/infinum/arkive/processor/shared/SourceFileClassifier.kt`
- Create: `processor/src/main/java/com/infinum/arkive/processor/specs/SourceFilesSpec.kt`
- Modify: `processor/src/main/java/com/infinum/arkive/processor/subprocessors/MetaDataSubprocessor.kt` (write the spec after `MetaDataSpec`)
- Test: `processor/src/test/java/com/infinum/arkive/processor/shared/SourceFileClassifierTest.kt`

**Interfaces:**
- Consumes: `SourceFiles` (Task 1).
- Produces:
  - `internal data class DeclarationFacts(val isPrivate: Boolean, val isComposableFunction: Boolean, val isInline: Boolean, val isReadOnlyComposable: Boolean)`
  - `internal data class FileFacts(val fileName: String, val declarations: List<DeclarationFacts>)`
  - `internal object SourceFileClassifier { fun attributableFileNames(files: List<FileFacts>): List<String> }`. Sorted, `.kt` only. A base name counts only when **every** file with that name qualifies.
  - KSP resource `arkive/source_files.json` (next to `components_meta_data.json`), written with `Dependencies.ALL_FILES`.

- [ ] **Step 1: Write the failing tests**

```kotlin
private fun composable(private: Boolean = false) = DeclarationFacts(private, true, false, false)
@Test fun onlyComposablesIsAttributable() = assertEquals(listOf("Card.kt"), classify(FileFacts("Card.kt", listOf(composable(), composable(private = true)))))
@Test fun publicValMakesFileUnattributable() = assertEquals(emptyList<String>(), classify(FileFacts("Colors.kt", listOf(composable(), DeclarationFacts(false, false, false, false)))))
@Test fun privateHelperKeepsFileAttributable() = assertEquals(listOf("Card.kt"), classify(FileFacts("Card.kt", listOf(composable(), DeclarationFacts(true, false, false, false)))))
@Test fun inlineOrReadOnlyComposableIsUnattributable() { /* isInline = true → []; isReadOnlyComposable = true → [] */ }
@Test fun nameClashWithUnattributableFileIsUnattributable() { /* two "Components.kt", one with a public val → [] */ }
@Test fun javaFilesAreNeverAttributable() { /* FileFacts("View.java", emptyList()) → [] */ }
```

- [ ] **Step 2: Run** `./gradlew :processor:test --tests '*SourceFileClassifierTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `SourceFileClassifier`. Then implement `SourceFilesSpec(codeGenerator, files: Sequence<KSFile>)`, which maps each `KSFile` to `FileFacts` (`Modifier.PRIVATE`, `Modifier.INLINE`, annotation short names `Composable` / `ReadOnlyComposable` with qualified-name check) and writes `toJson(SourceFiles(…))` via `createNewFileByPath(Dependencies.ALL_FILES, "arkive${File.separator}source_files", "json")`. Pass `resolver.getAllFiles()` from `MetaDataSubprocessor`.
- [ ] **Step 4: Run** the step 2 command plus `./gradlew :processor:build`. Expected: PASS, detekt clean.
- [ ] **Step 5: Commit** `feat(processor): report attributable source files`.

### Task 4: The shooter skips listed components

**Files:**
- Create: `composeUtils/src/main/java/com/infinum/arkive/composeutils/ArkiveShotSelection.kt`
- Modify: `processor/src/main/java/com/infinum/arkive/processor/specs/ComposeRunnerSpec.kt:56-89` (`getRunnerFunction`)
- Test: `composeUtils/src/test/java/com/infinum/arkive/composeutils/ArkiveShotSelectionTest.kt`, `processor/src/test/java/com/infinum/arkive/processor/specs/ComposeRunnerSpecTest.kt`

**Interfaces:**
- Produces: `public object ArkiveShotSelection { public fun isSkipped(componentId: String): Boolean }`. It reads the file named by system property `arkive.selection.skip` once (lazy), one id per line, blank lines ignored. Property absent or file missing means nothing is skipped. Testable core: `internal fun parse(text: String): Set<String>`.
- Generated shooter: each component's `try` block is wrapped in `if (isVerifyRun || !ArkiveShotSelection.isSkipped("<functionId>")) { … }`. `@ArkiveView`s (`ViewSpec`) are untouched: views are always shot.

- [ ] **Step 1: Write the failing tests**

```kotlin
// ArkiveShotSelectionTest
@Test fun parsesOneIdPerLine() = assertEquals(setOf("com-app-a", "com-app-b"), ArkiveShotSelection.parse("com-app-a\n\ncom-app-b\n"))
// ComposeRunnerSpecTest — add a spec built with one ComposeHolder whose function is unused<KSFunctionDeclaration>()
@Test fun skippedComponentsAreNotShotOutsideVerify() =
    assertTrue(source, source.contains("if (isVerifyRun || !ArkiveShotSelection.isSkipped(\"com-app-card\"))"))
```

- [ ] **Step 2: Run** `./gradlew :composeUtils:testDebugUnitTest --tests '*ArkiveShotSelectionTest' :processor:test --tests '*ComposeRunnerSpecTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** both. Reference the object through a `MemberName`/`ClassName` (`com.infinum.arkive.composeutils.ArkiveShotSelection`), never a string, so the import is generated. The Roborazzi path needs no change: its `shots()` collects parameters through the same shooter, so skipped ids never become parameters, and the existing empty-list sentinel covers "everything skipped".
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat: generated shooter skips components on the skip list`.

### Task 5: Fingerprint and selection logic (plugin, pure)

**Files:**
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/incremental/InputFingerprint.kt`
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/incremental/ShotSelector.kt`
- Test: `plugin/src/test/java/com/infinum/arkive/plugin/incremental/InputFingerprintTest.kt`, `ShotSelectorTest.kt`

**Interfaces:**
- Consumes: `IncrementalState`, `SourceFiles` (Task 1).
- Produces:
  - `internal object InputFingerprint { fun of(moduleDir: File, excludedDirs: List<File>, extraFiles: List<File>, classpath: List<File>): Map<String, String> }`. Keys: module-relative paths for files under `moduleDir`; `extra:<path relative to moduleDir.parent>` for `extraFiles`; `classpath:<absolute path>` for each classpath entry (a directory hashes its sorted relative paths plus contents). Values: lowercase hex SHA-256. Skips `excludedDirs` and any path segment starting with `.`.
  - `internal sealed interface Selection { data object All : Selection; data class Skip(val ids: Set<String>) : Selection }`
  - `internal object ShotSelector { fun select(previous: IncrementalState?, config: String, current: Map<String, String>, attributable: Set<String>): Selection }`

- [ ] **Step 1: Write the failing tests** (`TemporaryFolder`, like `UiTreeGrabberTest`)

```kotlin
// InputFingerprintTest
@Test fun excludedAndHiddenDirsAreNotHashed()   // build/, src/test/snapshots/, .gradle/ absent from keys
@Test fun contentChangeChangesHash()            // same path, new bytes → different value
@Test fun classpathEntriesArePrefixed()         // key starts with "classpath:"
// ShotSelectorTest — state: a → [Card.kt], b → [Screen.kt, Card.kt], c → [Other.kt]
@Test fun noPreviousStateSelectsAll()
@Test fun configChangeSelectsAll()
@Test fun unattributableChangeSelectsAll()      // "src/main/res/values/strings.xml" changed → All
@Test fun removedFileCountsAsChanged()          // "src/main/Gone.kt" in previous only, "Gone.kt" not attributable → All
@Test fun attributableChangeSkipsUntouched()    // Card.kt changed → Skip(setOf("c"))
@Test fun noChangeSkipsEverythingKnown()        // → Skip(setOf("a", "b", "c"))
@Test fun classpathChangeSelectsAll()           // "classpath:/x.jar" changed → All
```

- [ ] **Step 2: Run** `./gradlew :plugin:test --tests '*InputFingerprintTest' --tests '*ShotSelectorTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.** In `ShotSelector`, changed = keys whose value differs or that are present in only one map; a key is attributable when it ends in `.kt` and `File(key).name in attributable`. `java.security.MessageDigest` for hashing.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(plugin): fingerprint inputs and select shots to skip`.

### Task 6: `selectShots<Variant>` task and wiring

**Files:**
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/tasks/SelectShotsTask.kt`
- Modify: `plugin/src/main/java/com/infinum/arkive/plugin/extensions/ArkiveExtension.kt` (new property after `uiTree`)
- Modify: `plugin/src/main/java/com/infinum/arkive/plugin/ArkivePlugin.kt` (`addTaskWithVariant` at :172, plus a new `whenReady` block modelled on :256-276)
- Update: `plugin/api/plugin.api` (consumer-facing: one added property, additive only)

**Interfaces:**
- Consumes: `InputFingerprint`, `ShotSelector`, `SourceFiles`, `IncrementalState`.
- Produces:
  - `public val incrementalRecording: Property<Boolean>`, convention `false`, KDoc: opt-in, needs `uiTree`.
  - `internal abstract class SelectShotsTask : DefaultTask()` with `@get:Input enabled: Property<Boolean>`, `@get:Input forceFull: Property<Boolean>` (convention `false`), `@get:Input config: Property<String>`, `@get:Internal moduleDir`, `@get:Internal excludedDirs`, `@get:Internal extraFiles`, `@get:Classpath testClasspath: ConfigurableFileCollection`, `@get:Internal sourceFilesJson: RegularFileProperty` (KSP `arkive/source_files.json`), `@get:Internal stateFile`, `@get:OutputFile skipFile`, `@get:OutputFile pendingFile`. `outputs.upToDateWhen { false }`.
  - Task names `selectShots<Variant>`; files under `build/arkive/incremental/`.
- Behaviour: disabled → delete `skip.txt`, `pending.json` and `state.json`, write an empty `skip.txt`. Enabled → compute the fingerprint, write `pending.json` as `IncrementalState(config, fingerprint, emptyMap())`, and write `skip.txt` (empty for `All`, or a missing/unparseable state or `forceFull`; otherwise the ids). Log the outcome as one `warn` line: `Arkive: incremental recording — N component(s) kept, re-recording the rest` or `… re-recording everything (<reason>)`.

- [ ] **Step 1: Add the extension property** and register `selectShots<Variant>` in `addTaskWithVariant`. Wiring:
  - `config` = `listOf(variant, engineName, device, testApplication, enableVariants, enablePreviewParameters, previewThemes, ArkiveVersion.current).joinToString("|")`
  - `excludedDirs` = the module build dir and `adapter.snapshotsPath()`
  - `extraFiles` = the root project's `gradle/libs.versions.toml`, `gradle.properties`, `build.gradle(.kts)`, `settings.gradle(.kts)`, `buildSrc/`, `build-logic/`, whichever exist
  - `testClasspath` = the variant test task's classpath minus files under the module build dir
  - `generateShowcase<V>.dependsOn(selectShots<V>)` and `test<V>.mustRunAfter(selectShots<V>)`. Use `adapter.unitTestTaskName(variant)` and look it up lazily.
- [ ] **Step 2: Add the `whenReady` block.** If `generateShowcase<V>` is in the graph and `incrementalRecording && uiTree`:
  - When `check`, `build` or `test` is also in the graph, set `selectShots<V>.forceFull = true`.
  - Otherwise call `systemProperty("arkive.selection.skip", skipFile.absolutePath)` on the variant test task.
  - When `incrementalRecording` is true but `uiTree` is false, log one warning and set `forceFull`.
- [ ] **Step 3: Run** `./gradlew :plugin:build updateKotlinAbi`. Expected: BUILD SUCCESSFUL, `plugin.api` diff adds only `getIncrementalRecording`.
- [ ] **Step 4: Publish and smoke-test.** Run `./gradlew publishToMavenLocal`, then in `samples/` set `incrementalRecording.set(true)` in `sample/build.gradle.kts` and run `./gradlew :sample:generateShowcaseUatDebug --configuration-cache`. Expected: `re-recording everything (no previous state)`, BUILD SUCCESSFUL, configuration cache stored.
- [ ] **Step 5: Run it again** with no edits. Expected: `N component(s) kept`, test task UP-TO-DATE or every compose shot skipped.
- [ ] **Step 6: Run** `./gradlew :sample:check :sample:generateShowcaseUatDebug`. Expected: `re-recording everything (check/build/test in the same run)`, and the sample's own unit tests ran (count > 0 in the test report).
- [ ] **Step 7: Commit** `feat(plugin): selectShots task and incrementalRecording option` (sample flag change not committed yet).

### Task 7: Merge into the previous showcase and promote state

**Files:**
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/incremental/ShowcaseMerger.kt`
- Modify: `plugin/src/main/java/com/infinum/arkive/plugin/tasks/GenerateShowcaseTask.kt:107-157`
- Modify: `plugin/src/main/java/com/infinum/arkive/plugin/ArkivePlugin.kt` (wire the new task properties in `addTaskWithVariant`)
- Test: `plugin/src/test/java/com/infinum/arkive/plugin/incremental/ShowcaseMergerTest.kt`

**Interfaces:**
- Consumes: `Selection`/skip file (Task 6), `IncrementalState`, `uiTreeFiles` (Task 1).
- Produces:
  - `internal object ShowcaseMerger { fun merge(fresh: List<ShowcaseItem>, previous: List<ShowcaseItem>, skipped: Set<String>, currentIds: List<String>): MergeResult }`
  - `data class MergeResult(val items: List<ShowcaseItem>, val missingSkipped: Set<String>)`. Items are ordered as `currentIds`.
  - `internal fun componentFiles(items: List<ShowcaseItem>, treeFiles: (uiTreePath: String) -> List<String>?): Map<String, List<String>>`. An item is included only when its base and **every** variant have a `uiTreePath` whose `treeFiles` is non-null. The value is the sorted union.
  - `GenerateShowcaseTask` gains `@get:InputFile @get:Optional skipFile`, `@get:Internal pendingFile`, `@get:Internal stateFile`, and `outputs.doNotCacheIf("incremental merge reads previous output") { skipFile has content }`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun skippedIdKeepsPreviousItem()                       // previous a, skipped {a}, fresh [] → [prevA]
@Test fun skippedIdKeepsPreviousItemEvenWhenFreshExists()    // BASE retention re-grab: fresh a (no variants) vs prev a (variants) → prevA
@Test fun nonSkippedIdUsesFreshOnly()                        // previous b, fresh [] , skipped {} → [] (stale image not kept)
@Test fun removedComponentIsDropped()                        // previous c, currentIds without c → no c
@Test fun skippedIdWithoutPreviousItemInvalidatesState()     // skipped {d}, no prev/fresh d → missingSkipped == {d}
@Test fun componentFilesNeedEveryShotsTree()                 // one variant with null tree → id absent
```

- [ ] **Step 2: Run** `./gradlew :plugin:test --tests '*ShowcaseMergerTest'`. Expected: FAIL.
- [ ] **Step 3: Implement `ShowcaseMerger`** and `componentFiles`.
- [ ] **Step 4: Wire `GenerateShowcaseTask`.**
  - Keep the existing empty-grab early return unchanged, and don't promote state on that path. An empty grab almost always means the test task was UP-TO-DATE. Merging then would drop the views and new previews that were never re-run.
  - Read the previous `arkive-showcase.json` (absent means empty) and merge.
  - The "no usable snapshot" check now tests `merged.items` instead of the fresh items.
  - Run `applyRetention(grabbed, merged.items)`, then write the showcase.
  - Delete `images/` and `uitree/` files not referenced by `merged.items`.
  - Finally, if `missingSkipped` is empty and `pending.json` exists, write `state.json` = pending with `componentFiles` = fresh-item files (via `uiTreeFiles` on `<output>/<uiTreePath>`) plus the previous state's entries for kept ids. Otherwise delete `state.json` and warn `Arkive: showcase incomplete — next run re-records everything`.
- [ ] **Step 5: Run** `./gradlew :plugin:test --tests '*ShowcaseMergerTest' :plugin:build`. Expected: PASS.
- [ ] **Step 6: Commit** `feat(plugin): merge incremental recordings into the previous showcase`.

### Task 8: End-to-end proof on the samples, then docs

**Files:**
- Modify: `samples/sample/build.gradle.kts` (enable `incrementalRecording`)
- Modify: `README.md` (option + "delete `build/arkive/incremental/` to force a full run"), `CLAUDE.md` (an "Incremental recording" section with the design decisions above, in brief)

- [ ] **Step 1:** Run `./gradlew publishToMavenLocal`, then in `samples/` run `./gradlew :sample:generateShowcaseUatDebug --refresh-dependencies`. Expected: everything recorded and `build/arkive/incremental/state.json` exists with non-empty `componentFiles`.
- [ ] **Step 2:** Edit the body of one composable that lives in a file with only composables, then re-run. Expected: `N kept`, and only the components whose trees list that file get new PNG mtimes in `build/generated/arkive/showcase/images/`.
- [ ] **Step 3:** Edit a public non-composable `val` in the sample's theme/colors file, then re-run. Expected: `re-recording everything (…Colors.kt…)`.
- [ ] **Step 4:** Edit the composable from step 2 and revert it **without committing** (the git-hole scenario), then re-run. Expected: those components re-recorded and showcase matching the reverted code.
- [ ] **Step 5:** Run `./gradlew generateWebShowcase` and serve it (`python3 -m http.server` in the output dir). Expected: every component present, images load, the inspector works.
- [ ] **Step 6:** Run detekt plus the full module build (`./gradlew detekt :plugin:build :annotations:build :processor:build :testprocessor:build :metadata:build :composeUtils:build`). Expected: BUILD SUCCESSFUL.
- [ ] **Step 7: Commit** `docs: document incremental recording; enable it in the sample`.
