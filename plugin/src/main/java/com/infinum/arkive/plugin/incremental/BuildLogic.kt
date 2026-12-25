package com.infinum.arkive.plugin.incremental

import java.io.File

internal object BuildLogic {

    private val ROOT_FILE_EXTENSIONS = listOf(".gradle", ".gradle.kts", ".toml", ".properties")
    private const val GRADLE_DIR = "gradle"
    private const val WRAPPER_JAR = "wrapper/gradle-wrapper.jar"
    private val BUILD_LOGIC_DIRS = listOf("buildSrc", "build-logic")
    private const val BUILD_DIR = "build"
    private val BUILD_SCRIPT_PREFIXES = listOf("build.gradle", "settings.gradle")

    fun files(rootDir: File, includedBuildDirs: Collection<File>, ancestorDirs: Collection<File> = emptyList()): List<File> {
        val rootFiles = (listOf(rootDir) + ancestorDirs).flatMap { dir ->
            dir.listFiles().orEmpty().filter { file -> file.isFile && ROOT_FILE_EXTENSIONS.any(file.name::endsWith) }
        }
        val gradleDir = rootDir.resolve(GRADLE_DIR)
        val gradleFiles = walk(gradleDir).filter { it.relativeTo(gradleDir).invariantSeparatorsPath != WRAPPER_JAR }
        val buildLogic = (BUILD_LOGIC_DIRS.map(rootDir::resolve) + includedBuildDirs).flatMap(::walk)
        return (rootFiles + gradleFiles + buildLogic).map { it.absoluteFile.normalize() }.distinct().sorted()
    }

    private fun walk(dir: File): List<File> =
        dir.walkTopDown()
            .onEnter { entered -> entered == dir || !(entered.name.startsWith(".") || isBuildOutput(entered, dir)) }
            .filter { it.isFile }
            .toList()

    private fun isBuildOutput(entered: File, root: File): Boolean {
        val parent = entered.parentFile ?: return false
        return entered.name == BUILD_DIR &&
            (parent == root || parent.listFiles().orEmpty().any { file -> BUILD_SCRIPT_PREFIXES.any(file.name::startsWith) })
    }
}
