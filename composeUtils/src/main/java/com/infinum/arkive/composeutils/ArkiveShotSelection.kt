package com.infinum.arkive.composeutils

import java.io.File

public object ArkiveShotSelection {

    private const val SKIP_PROPERTY = "arkive.selection.skip"

    private val skipped: Set<String> by lazy {
        val path = System.getProperty(SKIP_PROPERTY)
        val file = path?.let(::File)
        if (file != null && file.isFile) parse(file.readText()) else emptySet()
    }

    public fun isSkipped(componentId: String): Boolean = componentId in skipped

    internal fun parse(text: String): Set<String> =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
