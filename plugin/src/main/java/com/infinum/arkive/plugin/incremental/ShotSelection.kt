package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.fromJson
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.SourceFiles
import java.io.File
import java.io.IOException

internal data class RecordingConfig(
    val variant: String,
    val engine: String,
    val device: String,
    val testApplication: String,
    val enableVariants: Boolean,
    val enablePreviewParameters: Boolean,
    val previewTheme: String,
    val previewThemes: Map<String, String>,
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
            version,
        ).joinToString("|")
}

internal object ShotSelection {

    const val SKIP_PROPERTY = "arkive.selection.skip"
    const val FULL_RUN = "check/build/test in the same run"
    const val NEEDS_UI_TREE = "incremental recording needs uiTree"
    private const val STATE_UNREADABLE = "state unreadable"
    private const val PREFIX = "Arkive: incremental recording —"

    fun fromState(
        stateFile: File,
        config: String,
        current: Map<String, String>,
        attributable: Set<String>,
    ): Selection {
        val previous = if (stateFile.exists()) {
            runCatching { fromJson<IncrementalState>(stateFile.readText()) }
                .getOrElse { return Selection.All(STATE_UNREADABLE) }
        } else {
            null
        }
        return ShotSelector.select(previous, config, current, attributable)
    }

    fun readSources(sourcesJson: File): Map<String, String> =
        runCatching { fromJson<Map<String, String>>(sourcesJson.readText()) }
            .getOrElse { throw IOException("unreadable ${sourcesJson.name}: ${it.message}", it) }

    fun attributableFileNames(sourceFilesJson: File): Set<String> =
        runCatching { fromJson<SourceFiles>(sourceFilesJson.readText()).attributableFileNames.toSet() }
            .getOrDefault(emptySet())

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
