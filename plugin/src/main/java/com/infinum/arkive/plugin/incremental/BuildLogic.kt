package com.infinum.arkive.plugin.incremental

import java.io.File

internal object BuildLogic {

    private val ROOT_FILE_EXTENSIONS = listOf(".gradle", ".gradle.kts", ".toml", ".properties")
    private const val GRADLE_DIR = "gradle"
    private const val WRAPPER_JAR = "wrapper/gradle-wrapper.jar"
    private val BUILD_LOGIC_DIRS = listOf("buildSrc", "build-logic")
    private const val BUILD_DIR = "build"

    fun files(rootDir: File, includedBuildDirs: Collection<File>): List<File> {
        val rootFiles = rootDir.listFiles().orEmpty()
            .filter { file -> file.isFile && ROOT_FILE_EXTENSIONS.any(file.name::endsWith) }
        val gradleDir = rootDir.resolve(GRADLE_DIR)
        val gradleFiles = walk(gradleDir).filter { it.relativeTo(gradleDir).invariantSeparatorsPath != WRAPPER_JAR }
        val buildLogic = (BUILD_LOGIC_DIRS.map(rootDir::resolve) + includedBuildDirs).flatMap(::walk)
        return (rootFiles + gradleFiles + buildLogic).map { it.absoluteFile.normalize() }.distinct().sorted()
    }

    private fun walk(dir: File): List<File> =
        dir.walkTopDown()
            .onEnter { entered -> entered == dir || !(entered.name == BUILD_DIR || entered.name.startsWith(".")) }
            .filter { it.isFile }
            .toList()
}
