package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.Component
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.ShowcaseItem
import com.infinum.arkive.metadata.uiTreeFiles
import java.io.File

internal data class MergeResult(
    val items: List<ShowcaseItem>,
    val missingSkipped: Set<String>,
)

internal object ShowcaseMerger {

    private val OUTPUT_DIRS = listOf("images", "uitree")

    fun merge(
        fresh: List<ShowcaseItem>,
        previous: List<ShowcaseItem>,
        skipped: Set<String>,
        current: List<Component>,
    ): MergeResult {
        val freshById = fresh.associateBy { it.component.id }
        val previousById = previous.associateBy { it.component.id }
        val currentById = current.associateBy { it.id }
        val ids = currentById.keys
        val items = ids.mapNotNull { id ->
            val kept = previousById[id]?.copy(component = currentById.getValue(id))
            if (id in skipped) kept ?: freshById[id] else freshById[id]
        }
        val missingSkipped = ids.filter { it in skipped && it !in previousById }.toSet()
        return MergeResult(items, missingSkipped)
    }

    fun shouldKeepPreviousOutput(
        grabbedEmpty: Boolean,
        previousExists: Boolean,
        currentIds: List<String>,
        skipped: Set<String>,
        testRanAgain: Boolean,
    ): Boolean =
        grabbedEmpty && previousExists &&
            !(skipped.isNotEmpty() && (skipped.containsAll(currentIds) || testRanAgain))

    fun keptIds(result: MergeResult, skipped: Set<String>): Set<String> =
        result.items
            .map { it.component.id }
            .filter { it in skipped && it !in result.missingSkipped }
            .toSet()

    fun promotedState(
        pending: IncrementalState?,
        merge: MergeResult,
        keptIds: Set<String>,
        freshFiles: Map<String, List<String>>,
        testRun: String?,
    ): IncrementalState? {
        if (pending == null || merge.missingSkipped.isNotEmpty()) {
            return null
        }
        val keptFiles = pending.componentFiles.filterKeys { it in keptIds }
        val componentFiles = (freshFiles.filterKeys { it !in keptIds } + keptFiles)
            .filterValues { it.isNotEmpty() }
            .toSortedMap()
        return pending.copy(componentFiles = componentFiles, testRun = testRun)
    }

    fun intactItems(showcaseDir: File, items: List<ShowcaseItem>): List<ShowcaseItem> =
        items.filter { item -> outputPaths(item).all { showcaseDir.resolve(it).isFile } }

    fun referencedPaths(items: List<ShowcaseItem>): Set<String> = items.flatMap(::outputPaths).toSet()

    fun pruneUnreferenced(showcaseDir: File, items: List<ShowcaseItem>): List<File> {
        val referenced = items.flatMap(::outputPaths).map { File(it).name }.toSet()
        return OUTPUT_DIRS.flatMap { dir ->
            showcaseDir.resolve(dir).listFiles()
                ?.filter { it.name !in referenced && !it.deleteRecursively() }
                .orEmpty()
        }
    }

    private fun outputPaths(item: ShowcaseItem): List<String> =
        listOfNotNull(item.snapshotPath, item.uiTreePath) +
            item.variants.flatMap { listOfNotNull(it.snapshotPath, it.uiTreePath) }
}

internal fun componentFiles(
    items: List<ShowcaseItem>,
    treeFiles: (uiTreePath: String) -> List<String>?,
): Map<String, List<String>> =
    items.mapNotNull { item -> shotFiles(item, treeFiles)?.let { item.component.id to it } }.toMap()

internal fun treeFiles(tree: File): List<String>? =
    runCatching { uiTreeFiles(tree.readText()) }.getOrNull()

private fun shotFiles(item: ShowcaseItem, treeFiles: (String) -> List<String>?): List<String>? {
    val perShot = (listOf(item.uiTreePath) + item.variants.map { it.uiTreePath }).map { it?.let(treeFiles) }
    if (null in perShot) {
        return null
    }
    return perShot.filterNotNull().flatten().toSortedSet().toList().ifEmpty { null }
}
