package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.metadata.model.Component
import com.infinum.arkive.metadata.model.ComponentsMetaData
import com.infinum.arkive.metadata.toJson
import com.infinum.arkive.plugin.extensions.SnapshotRetention
import java.io.File
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GenerateShowcaseTaskTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val goldens get() = folder.root.resolve("goldens")
    private val showcase get() = folder.root.resolve("build/showcase")
    private val images get() = showcase.resolve("images")
    private val showcaseJson get() = showcase.resolve("arkive-showcase.json")

    @Before
    fun setUp() {
        goldens.mkdirs()
        folder.root.resolve("build/ksp/arkive/components_meta_data.json").apply {
            parentFile.mkdirs()
            writeText(toJson(ComponentsMetaData(listOf(component("com-app-card")))))
        }
    }

    @Test
    fun imagesTheNewShowcaseDoesNotUseAreDropped() {
        images.mkdirs()
        images.resolve(snapshot("com-app-removed")).writeText("earlier run")
        goldens.resolve(snapshot("com-app-card")).writeText("card")
        goldens.resolve(snapshot("com-app-oldname")).writeText("orphaned golden")

        task().doOnRun()

        assertTrue(showcaseJson.readText().contains(snapshot("com-app-card")))
        assertEquals(listOf(snapshot("com-app-card")), images.list()!!.sorted())
    }

    @Test
    fun failedRunLeavesThePreviousShowcaseWithItsImages() {
        goldens.resolve(snapshot("com-app-card")).writeText("card")
        task().doOnRun()
        val previousJson = showcaseJson.readText()
        // Nothing the next run records matches a component, so it fails after the grab.
        goldens.resolve(snapshot("com-app-card")).delete()
        goldens.resolve(snapshot("com-app-unknown")).writeText("unknown")

        assertThrows(GradleException::class.java) { task().doOnRun() }

        assertEquals(previousJson, showcaseJson.readText())
        assertTrue(images.resolve(snapshot("com-app-card")).exists())
    }

    private fun task(): GenerateShowcaseTask =
        ProjectBuilder.builder().withProjectDir(folder.root).build().tasks
            .register("generateShowcase", GenerateShowcaseTask::class.java) { task ->
                task.outputDirectory.set(showcase)
                task.moduleDirectory.set(folder.root)
                task.buildDir.set(folder.root.resolve("build"))
                task.variant = "debug"
                task.moduleName = "app"
                task.kspResourcesPath = "ksp"
                task.snapshotsPath = "goldens"
                task.snapshotRetention = SnapshotRetention.ALL.name
                task.uiTreePath = "uitree-input"
            }
            .get()

    private fun snapshot(id: String) = "com.infinum.arkive_ArkiveSnapshotTestGenerator_$id.png"

    private fun component(id: String) = Component(
        id = id,
        name = id,
        functionName = id,
        packageName = "com.app",
        fileName = "Card.kt",
        group = "",
        tags = emptyList(),
        extraMetadata = emptyList(),
    )
}
