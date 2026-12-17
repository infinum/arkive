package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.metadata.toJson
import com.infinum.arkive.plugin.incremental.BuildLogic
import com.infinum.arkive.plugin.incremental.InputFingerprint
import com.infinum.arkive.plugin.incremental.ProjectTree
import com.infinum.arkive.plugin.incremental.ProjectTrees
import java.io.File
import java.io.IOException
import java.io.UncheckedIOException
import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Hashes the sources on every run, before any other task of the module reads them")
internal abstract class FingerprintSourcesTask : DefaultTask() {

    @get:Input
    abstract val incrementalEnabled: Property<Boolean>

    @get:Input
    abstract val projectPath: Property<String>

    @get:Internal
    abstract val moduleDir: DirectoryProperty

    @get:Internal
    abstract val excludedDirs: ConfigurableFileCollection

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val includedBuildDirs: ConfigurableFileCollection

    @get:Internal
    abstract val projectDirs: MapProperty<String, File>

    @get:Internal
    abstract val buildDirs: ConfigurableFileCollection

    @get:Internal
    abstract val dependencyGraph: Property<ResolvedComponentResult>

    @get:Internal
    abstract val declaredDependencies: MapProperty<String, List<String>>

    @get:OutputFile
    abstract val sourcesFile: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun fingerprint() {
        val output = sourcesFile.get().asFile
        output.delete()
        if (incrementalEnabled.get()) {
            hashSources()?.let { fingerprint ->
                output.parentFile.mkdirs()
                output.writeText(toJson(fingerprint))
            }
        }
    }

    private fun hashSources(): Map<String, String>? =
        try {
            val root = rootDir.get().asFile
            InputFingerprint.of(
                moduleDir = moduleDir.get().asFile,
                excludedDirs = excludedDirs.files.toList(),
                extraFiles = BuildLogic.files(root, includedBuildDirs.files, ancestorDirs()),
                extraBase = root,
                dependencies = dependencies(),
            )
        } catch (e: IOException) {
            failed(e)
        } catch (e: UncheckedIOException) {
            failed(e)
        }

    private fun ancestorDirs(): List<File> {
        val projects = projectDirs.get()
        return ProjectTrees.ancestorPaths(projectPath.get()).mapNotNull(projects::get)
    }

    private fun dependencies(): List<ProjectTree> {
        val projects = projectDirs.get()
        val self = projectPath.get()
        val paths = dependencyGraph.orNull
            ?.let { graph -> ProjectTrees.trackedPaths(self, ProjectTrees.projectPaths(graph), declaredDependencies.get()) }
            ?: projects.keys
        return ProjectTrees.dependencies(paths, self, projects, buildDirs.files)
    }

    private fun failed(error: Exception): Map<String, String>? {
        logger.warn("Arkive: incremental recording — hashing the sources failed: ${error.message}")
        return null
    }

    companion object {
        const val NAME = "fingerprintSources"
        const val DESCRIPTION = "Hashes the sources incremental recording compares against the previous recording"
        const val FILE = "sources.json"
    }
}
