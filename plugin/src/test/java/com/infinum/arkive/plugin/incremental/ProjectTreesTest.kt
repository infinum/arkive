package com.infinum.arkive.plugin.incremental

import java.io.File
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectTreesTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun nestedProjectDirsAreTheOtherProjectsInsideTheDir() {
        val root = File("/r")
        val app = File("/r/app")
        val feature = File("/r/app/feature")
        val appSibling = File("/r/app2")

        assertEquals(listOf(feature), ProjectTrees.nestedProjectDirs(app, listOf(root, app, feature, appSibling)))
        assertEquals(listOf(app, feature, appSibling), ProjectTrees.nestedProjectDirs(root, listOf(root, app, feature, appSibling)))
    }

    @Test
    fun dependenciesMapPathsToDirsAndExcludeBuildAndNestedProjectDirs() {
        val projects = mapOf(
            ":" to File("/r"),
            ":app" to File("/r/app"),
            ":lib" to File("/r/lib"),
            ":lib:inner" to File("/r/lib/inner"),
        )
        val buildDirs = listOf(File("/r/app/build"), File("/r/lib/build"))

        val trees = ProjectTrees.dependencies(listOf(":lib", ":app", ":unknown", ":lib"), ":app", projects, buildDirs)

        assertEquals(listOf(":lib"), trees.map { it.path })
        assertEquals(File("/r/lib"), trees.single().dir)
        assertTrue(trees.single().excludedDirs.containsAll(buildDirs + File("/r/lib/inner")))
    }

    @Test
    fun dependenciesExcludeTheirArkiveGoldenDirs() {
        val projects = mapOf(":app" to File("/r/app"), ":lib" to File("/r/lib"))

        val tree = ProjectTrees.dependencies(listOf(":lib"), ":app", projects, emptyList()).single()

        assertEquals(
            setOf(
                File("/r/lib/src/test/snapshots"),
                File("/r/lib/src/androidHostTest/snapshots"),
                File("/r/lib/src/androidUnitTest/snapshots"),
            ),
            tree.excludedDirs.toSet(),
        )
    }

    @Test
    fun projectPathsFollowProjectDependenciesTransitively() {
        val root = ProjectBuilder.builder().withProjectDir(temp.newFolder("root")).build()
        val app = child(root, "app")
        val lib = child(root, "lib")
        val core = child(root, "core")
        child(root, "unused")
        app.dependencies.add("implementation", lib)
        lib.dependencies.add("api", core)

        val graph = app.configurations.getByName("runtimeClasspath").incoming.resolutionResult.root

        assertEquals(setOf(":core", ":lib"), ProjectTrees.projectPaths(graph))
    }

    private fun child(root: org.gradle.api.Project, name: String) =
        ProjectBuilder.builder().withName(name).withParent(root).withProjectDir(File(root.projectDir, name)).build().also {
            it.pluginManager.apply("java-library")
        }
}
