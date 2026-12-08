package com.infinum.arkive.plugin.incremental

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BuildLogicTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun write(path: String): File =
        File(temp.root, path).apply {
            parentFile.mkdirs()
            writeText(path)
        }

    private fun collect(includedBuilds: List<File> = emptyList()): List<String> =
        BuildLogic.files(temp.root, includedBuilds).map { it.relativeTo(temp.root).invariantSeparatorsPath }

    @Test
    fun rootBuildFilesAreCollectedButNotOtherRootFiles() {
        listOf("build.gradle.kts", "settings.gradle", "android.gradle", "versions.toml", "gradle.properties", "local.properties")
            .forEach(::write)
        write("README.md")
        write("app/build.gradle.kts")

        assertEquals(
            listOf("android.gradle", "build.gradle.kts", "gradle.properties", "local.properties", "settings.gradle", "versions.toml"),
            collect(),
        )
    }

    @Test
    fun everythingUnderGradleDirExceptTheWrapperJar() {
        write("gradle/libs.versions.toml")
        write("gradle/android.gradle")
        write("gradle/plugins/src/main/kotlin/Convention.kt")
        write("gradle/wrapper/gradle-wrapper.properties")
        write("gradle/wrapper/gradle-wrapper.jar")
        write("gradle/plugins/build/classes/Convention.class")
        write("gradle/plugins/.gradle/state.bin")

        assertEquals(
            listOf(
                "gradle/android.gradle",
                "gradle/libs.versions.toml",
                "gradle/plugins/src/main/kotlin/Convention.kt",
                "gradle/wrapper/gradle-wrapper.properties",
            ),
            collect(),
        )
    }

    @Test
    fun buildSrcBuildLogicAndIncludedBuildsAreCollectedWithoutBuildOrHiddenDirs() {
        write("buildSrc/src/main/kotlin/Plugin.kt")
        write("buildSrc/build/classes/Plugin.class")
        write("build-logic/convention/build.gradle.kts")
        write("convention/src/main/kotlin/Android.kt")
        write("convention/build/out.jar")
        write("convention/.kotlin/session.bin")

        assertEquals(
            listOf(
                "build-logic/convention/build.gradle.kts",
                "buildSrc/src/main/kotlin/Plugin.kt",
                "convention/src/main/kotlin/Android.kt",
            ),
            collect(includedBuilds = listOf(File(temp.root, "convention"))),
        )
    }
}
