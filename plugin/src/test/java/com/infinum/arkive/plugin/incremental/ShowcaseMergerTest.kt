package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.Component
import com.infinum.arkive.metadata.model.ComponentVariant
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.ShowcaseItem
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShowcaseMergerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun component(id: String) =
        Component(id, id, id, "com.app", "File.kt", "", emptyList(), emptyList())

    private fun components(vararg ids: String) = ids.map(::component)

    private fun variant(id: String, value: String, tree: String? = null) =
        ComponentVariant("density", value, "images/${id}_density_$value.png", tree)

    private fun item(id: String, variants: List<ComponentVariant> = emptyList(), tree: String? = null) =
        ShowcaseItem(component(id), "images/$id.png", variants, tree)

    @Test
    fun skippedIdKeepsPreviousItem() {
        val prevA = item("a", listOf(variant("a", "ldpi")))

        val result = ShowcaseMerger.merge(
            fresh = emptyList(),
            previous = listOf(prevA),
            skipped = setOf("a"),
            current = components("a"),
        )

        assertEquals(listOf(prevA), result.items)
        assertEquals(emptySet<String>(), result.missingSkipped)
    }

    @Test
    fun keptItemTakesTheCurrentComponentMetadata() {
        val prevA = item("a", listOf(variant("a", "ldpi")))
        val renamed = component("a").copy(name = "Renamed", tags = listOf("new"))

        val result = ShowcaseMerger.merge(
            fresh = emptyList(),
            previous = listOf(prevA),
            skipped = setOf("a"),
            current = listOf(renamed),
        )

        assertEquals(listOf(prevA.copy(component = renamed)), result.items)
    }

    @Test
    fun skippedIdKeepsPreviousItemEvenWhenFreshExists() {
        val prevA = item("a", listOf(variant("a", "ldpi"), variant("a", "xxhdpi")))
        val freshA = item("a")

        val result = ShowcaseMerger.merge(
            fresh = listOf(freshA),
            previous = listOf(prevA),
            skipped = setOf("a"),
            current = components("a"),
        )

        assertEquals(listOf(prevA), result.items)
    }

    @Test
    fun nonSkippedIdUsesFreshOnly() {
        val prevB = item("b", listOf(variant("b", "ldpi")))
        val prevC = item("c", listOf(variant("c", "ldpi")))
        val freshC = item("c")

        val result = ShowcaseMerger.merge(
            fresh = listOf(freshC),
            previous = listOf(prevB, prevC),
            skipped = emptySet(),
            current = components("b", "c"),
        )

        assertEquals(listOf(freshC), result.items)
        assertEquals(emptySet<String>(), result.missingSkipped)
    }

    @Test
    fun removedComponentIsDropped() {
        val freshA = item("a")

        val result = ShowcaseMerger.merge(
            fresh = listOf(freshA),
            previous = listOf(item("c")),
            skipped = setOf("c"),
            current = components("a"),
        )

        assertEquals(listOf(freshA), result.items)
        assertEquals(emptySet<String>(), result.missingSkipped)
    }

    @Test
    fun skippedIdWithoutPreviousItemInvalidatesState() {
        val result = ShowcaseMerger.merge(
            fresh = emptyList(),
            previous = emptyList(),
            skipped = setOf("d"),
            current = components("d"),
        )

        assertEquals(emptyList<ShowcaseItem>(), result.items)
        assertEquals(setOf("d"), result.missingSkipped)
    }

    @Test
    fun skippedIdWithoutPreviousItemFallsBackToFreshAndStillInvalidates() {
        val freshD = item("d")

        val result = ShowcaseMerger.merge(
            fresh = listOf(freshD),
            previous = emptyList(),
            skipped = setOf("d"),
            current = components("d"),
        )

        assertEquals(listOf(freshD), result.items)
        assertEquals(setOf("d"), result.missingSkipped)
    }

    @Test
    fun itemsFollowCurrentIdsOrder() {
        val prevA = item("a")
        val freshB = item("b")
        val freshC = item("c")

        val result = ShowcaseMerger.merge(
            fresh = listOf(freshC, freshB),
            previous = listOf(prevA),
            skipped = setOf("a"),
            current = components("b", "a", "c"),
        )

        assertEquals(listOf(freshB, prevA, freshC), result.items)
    }

    @Test
    fun keptIdsAreSkippedIdsServedFromThePreviousShowcase() {
        val result = ShowcaseMerger.merge(
            fresh = listOf(item("b"), item("d")),
            previous = listOf(item("a")),
            skipped = setOf("a", "d"),
            current = components("a", "b", "d"),
        )

        assertEquals(setOf("a"), ShowcaseMerger.keptIds(result, setOf("a", "d")))
    }

    @Test
    fun componentFilesNeedEveryShotsTree() {
        val trees = mapOf(
            "uitree/a.json" to listOf("Card.kt"),
            "uitree/a_density_ldpi.json" to null,
            "uitree/b.json" to listOf("Theme.kt", "Button.kt"),
            "uitree/b_density_ldpi.json" to listOf("Button.kt", "Row.kt"),
        )
        val a = item("a", listOf(variant("a", "ldpi", "uitree/a_density_ldpi.json")), "uitree/a.json")
        val b = item("b", listOf(variant("b", "ldpi", "uitree/b_density_ldpi.json")), "uitree/b.json")

        val files = componentFiles(listOf(a, b)) { trees[it] }

        assertEquals(mapOf("b" to listOf("Button.kt", "Row.kt", "Theme.kt")), files)
    }

    @Test
    fun componentFilesNeedATreePathOnEveryShot() {
        val a = item("a", listOf(variant("a", "ldpi")), "uitree/a.json")
        val b = item("b")

        assertEquals(emptyMap<String, List<String>>(), componentFiles(listOf(a, b)) { listOf("Card.kt") })
    }

    @Test
    fun componentFilesLeaveOutAnEmptyUnion() {
        val a = item("a", tree = "uitree/a.json")

        assertEquals(emptyMap<String, List<String>>(), componentFiles(listOf(a)) { emptyList() })
    }

    @Test
    fun unreadableTreesHaveNoFiles() {
        val valid = temp.newFile("valid.json").apply { writeText("""{"id": "a", "files": ["Card.kt"]}""") }
        val noFiles = temp.newFile("no-files.json").apply { writeText("""{"id": "a"}""") }
        val malformed = temp.newFile("malformed.json").apply { writeText("{not json") }

        assertEquals(listOf("Card.kt"), treeFiles(valid))
        assertNull(treeFiles(noFiles))
        assertNull(treeFiles(malformed))
        assertNull(treeFiles(File(temp.root, "missing.json")))
    }

    @Test
    fun keptIdsCarryTheEntriesSelectionWroteIntoPending() {
        val pending = IncrementalState(
            "cfg",
            mapOf("Card.kt" to "2"),
            mapOf("a" to listOf("Avatar.kt"), "b" to listOf("Card.kt"), "gone" to listOf("Gone.kt")),
            attributableFiles = mapOf("Avatar.kt" to "s1", "Card.kt" to "s2"),
        )
        val merge = MergeResult(listOf(item("a"), item("b")), missingSkipped = emptySet())

        val promoted = ShowcaseMerger.promotedState(
            pending = pending,
            merge = merge,
            keptIds = setOf("a"),
            freshFiles = mapOf("b" to listOf("Card.kt", "Row.kt")),
            testRun = "run-2",
        )

        assertEquals(
            pending.copy(
                componentFiles = mapOf("a" to listOf("Avatar.kt"), "b" to listOf("Card.kt", "Row.kt")),
                testRun = "run-2",
            ),
            promoted,
        )
    }

    @Test
    fun missingSkippedMeansNoPromotion() {
        val pending = IncrementalState("cfg", mapOf("Card.kt" to "1"), emptyMap())
        val merge = MergeResult(listOf(item("a")), missingSkipped = setOf("d"))

        assertNull(
            ShowcaseMerger.promotedState(
                pending = pending,
                merge = merge,
                keptIds = emptySet(),
                freshFiles = mapOf("a" to listOf("Card.kt")),
                testRun = "run-2",
            ),
        )
    }

    @Test
    fun missingPendingMeansNoPromotion() {
        val merge = MergeResult(listOf(item("a")), missingSkipped = emptySet())

        assertNull(
            ShowcaseMerger.promotedState(
                pending = null,
                merge = merge,
                keptIds = emptySet(),
                freshFiles = mapOf("a" to listOf("Card.kt")),
                testRun = "run-2",
            ),
        )
    }

    @Test
    fun withoutSkipListAnEmptyGrabKeepsAnExistingShowcase() {
        listOf(true, false).forEach { ranAgain ->
            assertTrue(ShowcaseMerger.shouldKeepPreviousOutput(true, true, listOf("a"), emptySet(), ranAgain))
            assertTrue(ShowcaseMerger.shouldKeepPreviousOutput(true, true, emptyList(), emptySet(), ranAgain))
            assertFalse(ShowcaseMerger.shouldKeepPreviousOutput(true, false, listOf("a"), emptySet(), ranAgain))
            assertFalse(ShowcaseMerger.shouldKeepPreviousOutput(false, true, listOf("a"), emptySet(), ranAgain))
        }
    }

    @Test
    fun anEmptyGrabKeepsTheShowcaseWhenTheTestDidNotRunAgain() {
        assertTrue(ShowcaseMerger.shouldKeepPreviousOutput(true, true, listOf("a", "b"), setOf("a", "removed"), false))
    }

    @Test
    fun anEmptyGrabMergesWhenTheTestRanAgainSoFailedReShotsAreDropped() {
        assertFalse(ShowcaseMerger.shouldKeepPreviousOutput(true, true, listOf("a", "b"), setOf("a"), true))
    }

    @Test
    fun anEmptyGrabMergesWhenEveryCurrentIdWasSkipped() {
        listOf(true, false).forEach { ranAgain ->
            assertFalse(
                ShowcaseMerger.shouldKeepPreviousOutput(true, true, listOf("a", "b"), setOf("a", "b", "removed"), ranAgain),
            )
            assertFalse(ShowcaseMerger.shouldKeepPreviousOutput(true, true, emptyList(), setOf("removed"), ranAgain))
        }
    }

    @Test
    fun unreferencedImagesAndTreesArePruned() {
        val showcase = temp.newFolder("showcase")
        listOf("images/a.png", "images/a_density_ldpi.png", "images/stale.png", "uitree/a.json", "uitree/stale.json")
            .forEach { path -> showcase.resolve(path).apply { parentFile.mkdirs() }.writeText("x") }
        val a = item("a", listOf(variant("a", "ldpi")), "uitree/a.json")

        assertEquals(emptyList<File>(), ShowcaseMerger.pruneUnreferenced(showcase, listOf(a)))

        assertEquals(listOf("a.png", "a_density_ldpi.png"), showcase.resolve("images").list()!!.sorted())
        assertEquals(listOf("a.json"), showcase.resolve("uitree").list()!!.sorted())
    }

    @Test
    fun filesThatCannotBePrunedAreReported() {
        val showcase = temp.newFolder("showcase")
        val images = showcase.resolve("images").apply { mkdirs() }
        images.resolve("stale.png").writeText("x")
        images.setWritable(false)
        try {
            assumeFalse(Files.isWritable(images.toPath()))

            val undeletable = ShowcaseMerger.pruneUnreferenced(showcase, emptyList())

            assertEquals(listOf("stale.png"), undeletable.map { it.name })
            assertEquals(listOf("stale.png"), images.list()!!.sorted())
        } finally {
            images.setWritable(true)
        }
    }

    @Test
    fun previousItemsWithMissingFilesAreUnusable() {
        val showcase = temp.newFolder("showcase")
        listOf("images/a.png", "uitree/a.json", "images/b.png")
            .forEach { path -> showcase.resolve(path).apply { parentFile.mkdirs() }.writeText("x") }
        val a = item("a", tree = "uitree/a.json")
        val b = item("b", listOf(variant("b", "ldpi")))

        assertEquals(listOf(a), ShowcaseMerger.intactItems(showcase, listOf(a, b)))
    }

    @Test
    fun referencedPathsAreEveryImageAndTreeOfTheItems() {
        val items = listOf(item("a", listOf(variant("a", "ldpi", tree = "uitree/a_density_ldpi.json")), tree = "uitree/a.json"), item("b"))

        assertEquals(
            setOf("images/a.png", "uitree/a.json", "images/a_density_ldpi.png", "uitree/a_density_ldpi.json", "images/b.png"),
            ShowcaseMerger.referencedPaths(items),
        )
    }
}
