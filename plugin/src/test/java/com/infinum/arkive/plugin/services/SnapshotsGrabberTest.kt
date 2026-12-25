package com.infinum.arkive.plugin.services

import java.io.File
import org.gradle.api.logging.Logging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SnapshotsGrabberTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun golden(dir: File, name: String, text: String = name): File =
        File(dir, name).apply {
            parentFile.mkdirs()
            writeText(text)
        }

    @Test
    fun findingListsOnlyArkiveSnapshotsAndCopiesNothing() {
        val goldens = temp.newFolder("snapshots")
        golden(goldens, "com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png")
        golden(goldens, "nested/com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png")
        golden(goldens, "com.app_OwnTest_c.png")
        val images = File(temp.root, "showcase/images")

        val found = SnapshotsGrabberImpl(goldens, Logging.getLogger("test")).findSnapshots(images)

        assertEquals(
            setOf(
                "images${File.separatorChar}com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png",
                "images${File.separatorChar}com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png",
            ),
            found.map { it.relativePath }.toSet(),
        )
        assertFalse(images.exists())
    }

    @Test
    fun copyingTakesOnlyTheGivenSnapshotsReplacesExistingImagesAndDeletesNothing() {
        val goldens = temp.newFolder("snapshots")
        golden(goldens, "com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png", "new a")
        golden(goldens, "com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png", "new b")
        val images = temp.newFolder("showcase", "images")
        golden(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png", "old a")
        golden(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png", "kept b")
        golden(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_removed.png", "earlier run")
        val grabber = SnapshotsGrabberImpl(goldens, Logging.getLogger("test"))

        grabber.copySnapshots(grabber.findSnapshots(images).filter { it.sourceFile.name.endsWith("_a.png") }, images)

        assertEquals("new a", File(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png").readText())
        assertEquals("kept b", File(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png").readText())
        assertEquals("earlier run", File(images, "com.infinum.arkive_ArkiveSnapshotTestGenerator_removed.png").readText())
    }
}
