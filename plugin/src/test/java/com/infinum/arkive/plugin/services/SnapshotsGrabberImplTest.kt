package com.infinum.arkive.plugin.services

import java.io.File
import org.gradle.api.logging.Logging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SnapshotsGrabberImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val logger = Logging.getLogger(SnapshotsGrabberImplTest::class.java)

    @Test
    fun freshSnapshotsReplaceStaleImages() {
        val goldens = folder.newFolder("snapshots")
        File(goldens, "images").mkdirs()
        File(goldens, "images/com.infinum.arkive_Test_com-app-card.png").writeText("new")
        File(goldens, "images/consumer_OwnTest_card.png").writeText("consumer")
        val images = folder.newFolder("showcase", "images")
        File(images, "com.infinum.arkive_Test_testMethod_com-app-card.png").writeText("other engine")
        File(images, "com.infinum.arkive_Test_com-app-removed.png").writeText("removed component")

        val grabbed = SnapshotsGrabberImpl(goldens, logger).grabSnapshots(images)

        assertEquals(listOf("images/com.infinum.arkive_Test_com-app-card.png"), grabbed.map { it.relativePath })
        assertEquals(listOf("com.infinum.arkive_Test_com-app-card.png"), images.list()!!.sorted())
        assertEquals("new", File(images, "com.infinum.arkive_Test_com-app-card.png").readText())
    }

    @Test
    fun previousImagesSurviveWhenNothingWasRecorded() {
        // Under snapshotRetention NONE an up-to-date record task leaves no goldens; the
        // task then keeps the previous showcase, which still needs its images.
        val goldens = folder.newFolder("snapshots")
        File(goldens, "consumer_OwnTest_card.png").writeText("consumer")
        val images = folder.newFolder("showcase", "images")
        File(images, "com.infinum.arkive_Test_com-app-card.png").writeText("previous")

        val grabbed = SnapshotsGrabberImpl(goldens, logger).grabSnapshots(images)

        assertTrue(grabbed.isEmpty())
        assertEquals(listOf("com.infinum.arkive_Test_com-app-card.png"), images.list()!!.sorted())
    }

    @Test
    fun unreferencedImagesArePrunedButGoldensStay() {
        // Under snapshotRetention ALL a renamed component's old golden stays in the golden
        // directory, so every grab copies it again; the showcase JSON no longer uses it.
        val goldens = folder.newFolder("snapshots")
        File(goldens, "com.infinum.arkive_Test_com-app-card.png").writeText("current")
        File(goldens, "com.infinum.arkive_Test_com-app-oldname.png").writeText("orphan")
        val images = folder.newFolder("showcase", "images")
        val grabber = SnapshotsGrabberImpl(goldens, logger)
        grabber.grabSnapshots(images)

        val pruned = grabber.pruneUnreferenced(images, setOf("com.infinum.arkive_Test_com-app-card.png"))

        assertEquals(1, pruned)
        assertEquals(listOf("com.infinum.arkive_Test_com-app-card.png"), images.list()!!.sorted())
        assertEquals(
            listOf("com.infinum.arkive_Test_com-app-card.png", "com.infinum.arkive_Test_com-app-oldname.png"),
            goldens.list()!!.sorted(),
        )
    }
}
