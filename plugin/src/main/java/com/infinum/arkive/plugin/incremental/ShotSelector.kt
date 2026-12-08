package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.IncrementalState
import java.io.File

internal sealed interface Selection {
    data object All : Selection

    data class Skip(val ids: Set<String>) : Selection
}

internal object ShotSelector {

    private const val EXTRA_PREFIX = "extra:"
    private const val CLASSPATH_PREFIX = "classpath:"
    private const val KOTLIN_EXTENSION = ".kt"

    fun select(
        previous: IncrementalState?,
        config: String,
        current: Map<String, String>,
        attributable: Set<String>,
    ): Selection {
        if (previous == null || previous.config != config) {
            return Selection.All
        }
        val changed = (previous.fingerprint.keys + current.keys)
            .filter { previous.fingerprint[it] != current[it] }
        if (changed.any { !isAttributable(it, attributable) }) {
            return Selection.All
        }
        val changedNames = changed.map { File(it).name }.toSet()
        val skip = previous.componentFiles
            .filterValues { files -> files.none { it in changedNames } }
            .keys
        return Selection.Skip(skip)
    }

    private fun isAttributable(key: String, attributable: Set<String>): Boolean =
        !key.startsWith(EXTRA_PREFIX) &&
            !key.startsWith(CLASSPATH_PREFIX) &&
            key.endsWith(KOTLIN_EXTENSION) &&
            File(key).name in attributable
}
