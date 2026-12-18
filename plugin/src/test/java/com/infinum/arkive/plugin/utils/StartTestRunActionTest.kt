package com.infinum.arkive.plugin.utils

import java.io.File
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StartTestRunActionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun task() =
        ProjectBuilder.builder().withProjectDir(temp.newFolder()).build().tasks.register("test").get()

    @Test
    fun clearsStaleTreesAndStampsTheRun() {
        val trees = temp.newFolder("uitree")
        File(trees, "stale.json").writeText("{}")

        StartTestRunAction(trees).execute(task())

        assertFalse(File(trees, "stale.json").exists())
        assertEquals(listOf("test-run.txt"), trees.list()?.toList())
        assertNotNull(StartTestRunAction.read(trees))
    }

    @Test
    fun everyRunGetsANewStamp() {
        val trees = temp.newFolder("uitree")

        StartTestRunAction(trees).execute(task())
        val first = StartTestRunAction.read(trees)
        StartTestRunAction(trees).execute(task())

        assertNotEquals(first, StartTestRunAction.read(trees))
    }

    @Test
    fun aMissingDirectoryIsCreated() {
        val trees = File(temp.root, "absent")

        StartTestRunAction(trees).execute(task())

        assertNotNull(StartTestRunAction.read(trees))
    }

    @Test
    fun anUnstampedDirectoryHasNoRun() {
        val trees = temp.newFolder("uitree")
        File(trees, "a.json").writeText("{}")

        assertNull(StartTestRunAction.read(trees))
        assertNull(StartTestRunAction.read(File(temp.root, "absent")))
    }

    @Test
    fun aDirectoryThatCannotBeClearedFailsTheTask() {
        val locked = File(temp.newFolder("uitree"), "locked").apply { mkdirs() }
        File(locked, "stale.json").writeText("{}")
        locked.setWritable(false)
        val task = task()
        try {
            assumeFalse("running with permissions that ignore read-only dirs", locked.canWrite())

            assertThrows(GradleException::class.java) { StartTestRunAction(locked.parentFile).execute(task) }
        } finally {
            locked.setWritable(true)
        }
    }
}
