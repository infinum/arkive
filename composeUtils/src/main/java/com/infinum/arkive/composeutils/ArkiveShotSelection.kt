package com.infinum.arkive.composeutils

import java.io.File

public object ArkiveShotSelection {

    private const val SKIP_PROPERTY = "arkive.selection.skip"

    @Volatile
    private var loaded: Loaded? = null

    public fun isSkipped(componentId: String): Boolean = componentId in skipped()

    internal fun parse(text: String): Set<String> =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private fun skipped(): Set<String> {
        val path = System.getProperty(SKIP_PROPERTY)
        loaded?.takeIf { it.path == path }?.let { return it.ids }
        val file = path?.let(::File)
        val ids = if (file != null && file.isFile) parse(file.readText()) else emptySet()
        loaded = Loaded(path, ids)
        return ids
    }

    private data class Loaded(val path: String?, val ids: Set<String>)
}
