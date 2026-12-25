package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.SnapshotNames
import com.infinum.arkive.metadata.fromJson
import com.infinum.arkive.metadata.model.ArkiveModule
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.ShowcaseItem
import com.infinum.arkive.metadata.model.SourceFiles
import java.io.File
import java.io.IOException
import java.nio.file.Files

internal data class RecordingConfig(
    val variant: String,
    val engine: String,
    val device: String,
    val testApplication: String,
    val enableVariants: Boolean,
    val enablePreviewParameters: Boolean,
    val previewTheme: String,
    val previewThemes: Map<String, String>,
    val snapshotRetention: String,
    val version: String,
) {
    fun key(): String =
        listOf(
            variant,
            engine,
            device,
            testApplication,
            enableVariants,
            enablePreviewParameters,
            previewTheme,
            previewThemes,
            snapshotRetention,
            version,
        ).joinToString("|")
}

internal data class Goldens(
    val retention: String,
    val fileNames: Collection<String>,
    val changedIds: Set<String> = emptySet(),
)

internal data class Decision(
    val selection: Selection,
    val pending: IncrementalState,
)

internal object ShotSelection {

    const val SKIP_PROPERTY = "arkive.selection.skip"
    const val FULL_RUN = "check/build/test in the same run"
    const val NEEDS_UI_TREE = "incremental recording needs uiTree"
    const val SEVERAL_VARIANTS = "several variants in the same run"
    const val NO_RETENTION = "NONE"
    private const val STATE_UNREADABLE = "state unreadable"
    private const val PREFIX = "Arkive: incremental recording —"
    private val BASE_GOLDEN_PREFIXES = listOf(
        SnapshotNames.FILE_PREFIX,
        "${SnapshotNames.FILE_PREFIX}${SnapshotNames.PAPARAZZI_BASE_METHOD}_",
    ).map { it.lowercase() }
    private const val PNG_EXTENSION = ".png"

    fun fullRunReason(uiTree: Boolean, fullRunTaskInGraph: Boolean, showcaseVariants: Int): String? =
        when {
            !uiTree -> NEEDS_UI_TREE
            fullRunTaskInGraph -> FULL_RUN
            showcaseVariants > 1 -> SEVERAL_VARIANTS
            else -> null
        }

    fun decide(
        stateFile: File,
        current: IncrementalState,
        attributable: Map<String, String>,
        forceFullReason: String?,
        goldens: Goldens,
    ): Decision {
        val previous = readState(stateFile)
        val selection = when {
            forceFullReason != null -> Selection.All(forceFullReason)
            previous.isFailure -> Selection.All(STATE_UNREADABLE)
            else -> keepRecordedGoldens(
                ShotSelector.select(previous.getOrNull(), current.config, current.fingerprint, attributable),
                goldens,
            )
        }
        val carried = (selection as? Selection.Skip)
            ?.let { skip -> previous.getOrNull()?.componentFiles.orEmpty().filterKeys { it in skip.ids } }
            .orEmpty()
        return Decision(
            selection,
            current.copy(
                componentFiles = carried,
                attributableFiles = attributable.toSortedMap(),
                testRun = previous.getOrNull()?.testRun,
            ),
        )
    }

    fun keepRecordedGoldens(selection: Selection, goldens: Goldens): Selection {
        if (selection !is Selection.Skip || goldens.retention == NO_RETENTION) {
            return selection
        }
        val fileNames = goldens.fileNames.mapTo(HashSet()) { it.lowercase() }
        return Selection.Skip(
            selection.ids.filterTo(sortedSetOf()) { id ->
                id !in goldens.changedIds &&
                    BASE_GOLDEN_PREFIXES.any { prefix -> "$prefix${id.lowercase()}$PNG_EXTENSION" in fileNames }
            },
        )
    }

    fun idsWithChangedGoldens(goldenFiles: Collection<File>, showcaseDir: File, items: List<ShowcaseItem>): Set<String> {
        val goldensByName = goldenFiles.associateBy { it.name.lowercase() }
        return items
            .filter { item ->
                (listOf(item.snapshotPath) + item.variants.map { it.snapshotPath }).any { path ->
                    val golden = goldensByName[File(path).name.lowercase()]
                    golden != null && !sameContent(golden, showcaseDir.resolve(path))
                }
            }
            .mapTo(sortedSetOf()) { it.component.id }
    }

    fun showcaseItems(showcaseFile: File): List<ShowcaseItem> =
        runCatching { fromJson<ArkiveModule>(showcaseFile.readText()).items }.getOrDefault(emptyList())

    private fun sameContent(golden: File, image: File): Boolean =
        image.isFile && Files.mismatch(golden.toPath(), image.toPath()) == -1L

    private fun readState(stateFile: File): Result<IncrementalState?> =
        if (stateFile.exists()) {
            runCatching { fromJson<IncrementalState>(stateFile.readText()) }
        } else {
            Result.success(null)
        }

    fun readSources(sourcesJson: File): Map<String, String> =
        runCatching { fromJson<Map<String, String>>(sourcesJson.readText()) }
            .getOrElse { throw IOException("unreadable ${sourcesJson.name}: ${it.message}", it) }

    fun attributableFiles(sourceFilesJson: File): Map<String, String> =
        runCatching { fromJson<SourceFiles>(sourceFilesJson.readText()).attributableFiles }
            .getOrDefault(emptyMap())

    fun fingerprintFailed(error: Exception): Selection.All =
        Selection.All("fingerprint failed: ${error.message}")

    fun skipList(selection: Selection): String =
        when (selection) {
            is Selection.All -> ""
            is Selection.Skip -> selection.ids.sorted().joinToString("") { "$it\n" }
        }

    fun message(selection: Selection): String =
        when (selection) {
            is Selection.All -> "$PREFIX re-recording everything (${selection.reason})"
            is Selection.Skip -> "$PREFIX ${selection.ids.size} component(s) kept, re-recording the rest"
        }
}
