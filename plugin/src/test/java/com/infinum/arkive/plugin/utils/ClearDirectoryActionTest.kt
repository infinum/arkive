package com.infinum.arkive.plugin.utils

import java.io.File
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClearDirectoryActionTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun clearsTheDirectoryBeforeTheTaskRuns() {
        val trees = temp.newFolder("uitree")
        File(trees, "stale.json").writeText("{}")
        val task = ProjectBuilder.builder().withProjectDir(temp.newFolder("project")).build().tasks.register("test").get()

        ClearDirectoryAction(trees).execute(task)

        assertFalse(trees.exists())
    }

    @Test
    fun aMissingDirectoryIsFine() {
        val task = ProjectBuilder.builder().withProjectDir(temp.newFolder("project")).build().tasks.register("test").get()

        ClearDirectoryAction(File(temp.root, "absent")).execute(task)

        assertFalse(File(temp.root, "absent").exists())
    }

    @Test
    fun aDirectoryThatCannotBeClearedFailsTheTask() {
        val locked = File(temp.newFolder("uitree"), "locked").apply { mkdirs() }
        File(locked, "stale.json").writeText("{}")
        locked.setWritable(false)
        val task = ProjectBuilder.builder().withProjectDir(temp.newFolder("project")).build().tasks.register("test").get()
        try {
            assumeFalse("running with permissions that ignore read-only dirs", locked.canWrite())

            assertThrows(GradleException::class.java) { ClearDirectoryAction(locked.parentFile).execute(task) }
        } finally {
            locked.setWritable(true)
        }
    }
}
