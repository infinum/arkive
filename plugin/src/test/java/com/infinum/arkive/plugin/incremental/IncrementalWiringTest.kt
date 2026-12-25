package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.plugin.extensions.ArkiveExtension
import com.infinum.arkive.plugin.tasks.FingerprintSourcesTask
import java.io.File
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.Delete
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IncrementalWiringTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun withTheFlagOnEveryProjectsTasksRunAfterTheModulesFingerprint() {
        val (app, lib) = projects(incremental = true)
        val fingerprint = app.tasks.register("fingerprintSourcesDebug", FingerprintSourcesTask::class.java).get()

        val appTask = app.tasks.register("compileDebugKotlin").get()
        val libTask = lib.tasks.register("mergeDebugResources").get()

        assertEquals(setOf(fingerprint), runsAfter(appTask))
        assertEquals(setOf(fingerprint), runsAfter(libTask))
    }

    @Test
    fun deleteAndFingerprintTasksNeverWaitForAFingerprint() {
        val (app, lib) = projects(incremental = true)
        app.tasks.register("fingerprintSourcesDebug", FingerprintSourcesTask::class.java)

        val libClean = lib.tasks.register("clean", Delete::class.java).get()
        val libFingerprint = lib.tasks.register("fingerprintSourcesDebug", FingerprintSourcesTask::class.java).get()

        assertEquals(emptySet<Task>(), runsAfter(libClean))
        assertEquals(emptySet<Task>(), runsAfter(libFingerprint))
    }

    @Test
    fun withTheFlagOffNothingWaitsForAFingerprint() {
        val (app, lib) = projects(incremental = false)
        app.tasks.register("fingerprintSourcesDebug", FingerprintSourcesTask::class.java)

        val appTask = app.tasks.register("compileDebugKotlin").get()
        val libTask = lib.tasks.register("mergeDebugResources").get()

        assertEquals(emptySet<Task>(), runsAfter(appTask))
        assertEquals(emptySet<Task>(), runsAfter(libTask))
    }

    private fun runsAfter(task: Task): Set<Task> = task.mustRunAfter.getDependencies(task).toSet()

    private fun projects(incremental: Boolean): Pair<Project, Project> {
        val root = ProjectBuilder.builder().withProjectDir(temp.newFolder("root")).build()
        val app = child(root, "app")
        val lib = child(root, "lib")
        app.extensions.create("arkive", ArkiveExtension::class.java).incrementalRecording.set(incremental)
        IncrementalWiring.orderAfterFingerprints(app)
        return app to lib
    }

    private fun child(root: Project, name: String) =
        ProjectBuilder.builder().withName(name).withParent(root).withProjectDir(File(root.projectDir, name)).build()
}
