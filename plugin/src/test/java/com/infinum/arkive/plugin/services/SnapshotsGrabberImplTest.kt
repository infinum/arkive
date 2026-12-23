package com.infinum.arkive.plugin.services

import java.io.File
import java.nio.file.Files
import org.gradle.api.logging.Logging
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val CARD = "com.infinum.arkive_Test_com-app-card.png"
private const val OLD_NAME = "com.infinum.arkive_Test_com-app-oldname.png"

class SnapshotsGrabberImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val logger = Logging.getLogger(SnapshotsGrabberImplTest::class.java)

    @Test
    fun grabCopiesArkiveGoldensAndDeletesNothing() {
        // Until the new showcase JSON is written, the files the previous one names must exist;
        // same-named ones may already hold the new image.
        val goldens = folder.newFolder("snapshots")
        File(goldens, "images").mkdirs()
        File(goldens, "images/$CARD").writeText("new")
        File(goldens, "images/consumer_OwnTest_card.png").writeText("consumer")
        val images = folder.newFolder("showcase", "images")
        File(images, CARD).writeText("previous")
        File(images, OLD_NAME).writeText("previous")

        val grabbed = SnapshotsGrabberImpl(goldens, logger).grabSnapshots(images)

        assertEquals(listOf("images/$CARD"), grabbed.map { it.relativePath })
        assertEquals(listOf(CARD, OLD_NAME), images.list()!!.sorted())
        assertEquals("new", File(images, CARD).readText())
    }

    @Test
    fun pruneDeletesUnusedImagesButNoGoldens() {
        // Under snapshotRetention ALL a renamed component's old golden stays in the golden
        // directory, so every grab copies it again; the showcase JSON no longer uses it.
        val goldens = folder.newFolder("snapshots")
        File(goldens, CARD).writeText("current")
        File(goldens, OLD_NAME).writeText("orphan")
        val images = folder.newFolder("showcase", "images")
        File(images, "com.infinum.arkive_Test_testMethod_com-app-card.png").writeText("other engine")
        val grabber = SnapshotsGrabberImpl(goldens, logger)
        grabber.grabSnapshots(images)

        val pruned = grabber.pruneUnreferenced(images, setOf(CARD))

        assertEquals(2, pruned)
        assertEquals(listOf(CARD), images.list()!!.sorted())
        assertEquals(listOf(CARD, OLD_NAME), goldens.list()!!.sorted())
    }

    @Test
    fun pruneCountsOnlyImagesItCouldDelete() {
        val images = folder.newFolder("showcase", "images")
        File(images, OLD_NAME).writeText("orphan")
        images.setWritable(false)
        try {
            // root ignores directory permissions, so there is nothing to test then.
            assumeFalse(Files.isWritable(images.toPath()))

            val pruned = SnapshotsGrabberImpl(folder.root, logger).pruneUnreferenced(images, setOf(CARD))

            assertEquals(0, pruned)
            assertEquals(listOf(OLD_NAME), images.list()!!.sorted())
        } finally {
            images.setWritable(true)
        }
    }
}
