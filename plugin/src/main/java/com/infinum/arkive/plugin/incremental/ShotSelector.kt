package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.IncrementalState
import java.io.File

internal sealed interface Selection {
    data class All(val reason: String) : Selection

    data class Skip(val ids: Set<String>) : Selection
}

internal object ShotSelector {

    private val UNATTRIBUTABLE_PREFIXES = listOf(
        InputFingerprint.EXTRA_PREFIX,
        InputFingerprint.PROJECT_PREFIX,
        InputFingerprint.CLASSPATH_KEY,
    )
    private const val KOTLIN_EXTENSION = ".kt"

    fun select(
        previous: IncrementalState?,
        config: String,
        current: Map<String, String>,
        attributable: Map<String, String>,
    ): Selection {
        if (previous == null) {
            return Selection.All("no previous state")
        }
        if (previous.config != config) {
            return Selection.All("configuration changed")
        }
        val changed = (previous.fingerprint.keys + current.keys)
            .filter { previous.fingerprint[it] != current[it] }
        changed.sorted().firstOrNull { !keepsAttribution(it, attributable, previous) }?.let { key ->
            return Selection.All("$key changed")
        }
        val changedNames = changed.map { File(it).name }.toSet()
        val skip = previous.componentFiles
            .filterValues { files -> files.none { it in changedNames } }
            .keys
        return Selection.Skip(skip)
    }

    private fun keepsAttribution(key: String, attributable: Map<String, String>, previous: IncrementalState): Boolean {
        val signatures = attributable[File(key).name]
        return signatures != null &&
            UNATTRIBUTABLE_PREFIXES.none(key::startsWith) &&
            key.endsWith(KOTLIN_EXTENSION) &&
            key in previous.fingerprint &&
            previous.attributableFiles[File(key).name] == signatures
    }
}
