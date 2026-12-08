package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.plugin.consumers.ConsumerAdapter
import com.infinum.arkive.plugin.extensions.ArkiveExtension
import com.infinum.arkive.plugin.tasks.FingerprintSourcesTask
import com.infinum.arkive.plugin.tasks.GenerateShowcaseTask
import com.infinum.arkive.plugin.tasks.SelectShotsTask
import com.infinum.arkive.plugin.uitree.UiTreeWiring
import com.infinum.arkive.plugin.utils.ArkiveVersion
import com.infinum.arkive.plugin.utils.ClearDirectoryAction
import com.infinum.arkive.plugin.utils.SkipListArgumentProvider
import com.infinum.arkive.plugin.utils.capFirst
import java.io.File
import java.util.concurrent.Callable
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.execution.TaskExecutionGraph
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test

internal object IncrementalWiring {

    private const val STATE_FILE = "state.json"
    private const val PENDING_FILE = "pending.json"
    private const val SKIP_FILE = "skip.txt"
    private const val SOURCE_FILES = "arkive/source_files.json"

    private val ROOT_FILES = listOf(
        "gradle/libs.versions.toml",
        "gradle.properties",
        "build.gradle",
        "build.gradle.kts",
        "settings.gradle",
        "settings.gradle.kts",
    )
    private val ROOT_BUILD_LOGIC_DIRS = listOf("buildSrc", "build-logic")
    private val BUILD_LOGIC_EXCLUDES = listOf("**/build/**", "**/.*/**")
    private val FULL_RUN_TASKS = listOf("check", "build", "test")

    fun selectTaskName(variant: String): String = "${SelectShotsTask.NAME}${variant.capFirst}"

    fun fingerprintTaskName(variant: String): String = "${FingerprintSourcesTask.NAME}${variant.capFirst}"

    fun orderAfterFingerprints(project: Project) {
        val extension = project.extensions.getByType(ArkiveExtension::class.java)
        fun whenEnabled(tasks: () -> Collection<Task>) = Callable {
            if (extension.incrementalRecording.get()) tasks() else emptyList()
        }
        val fingerprints = whenEnabled { project.tasks.withType(FingerprintSourcesTask::class.java).toList() }
        val deletes = whenEnabled { project.tasks.withType(Delete::class.java).toList() }
        project.tasks.configureEach { task ->
            when (task) {
                is FingerprintSourcesTask -> task.shouldRunAfter(deletes)
                is Delete -> Unit
                else -> task.mustRunAfter(fingerprints)
            }
        }
    }

    fun registerSelectTask(
        project: Project,
        adapter: ConsumerAdapter,
        variant: String,
        engineName: Provider<String>,
    ): TaskProvider<SelectShotsTask> {
        val extension = project.extensions.getByType(ArkiveExtension::class.java)
        val buildDirectory = project.layout.buildDirectory
        val incrementalDir = buildDirectory.dir(SelectShotsTask.DIRECTORY)
        val variantDir = incrementalDir.map { it.dir(variant.ifEmpty { "default" }) }
        val testTaskName = adapter.unitTestTaskName(variant)
        val fingerprintTask = project.tasks.register(fingerprintTaskName(variant), FingerprintSourcesTask::class.java) { task ->
            task.group = GenerateShowcaseTask.GROUP
            task.description = FingerprintSourcesTask.DESCRIPTION
            task.incrementalEnabled.set(extension.incrementalRecording)
            task.projectPath.set(project.path)
            task.moduleDir.set(project.layout.projectDirectory)
            task.excludedDirs.from(buildDirectory, project.layout.projectDirectory.dir(adapter.snapshotsPath()))
            task.extraFiles.from(rootBuildInputs(project))
            task.sourcesFile.set(variantDir.map { it.file(FingerprintSourcesTask.FILE) })
        }
        val selectTask = project.tasks.register(selectTaskName(variant), SelectShotsTask::class.java) { task ->
            task.group = GenerateShowcaseTask.GROUP
            task.description = SelectShotsTask.DESCRIPTION
            task.dependsOn(fingerprintTask)
            task.incrementalEnabled.set(extension.incrementalRecording)
            task.config.set(project.provider { recordingConfig(extension, variant, engineName.get()).key() })
            task.sourcesFile.set(fingerprintTask.flatMap { it.sourcesFile })
            task.testClasspath.from(Callable { testClasspathOutsideBuildDir(project, testTaskName) })
            task.sourceFilesJson.set(buildDirectory.dir(adapter.kspResourcesPath(variant)).map { it.file(SOURCE_FILES) })
            task.stateFile.set(incrementalDir.map { it.file(STATE_FILE) })
            task.skipFile.set(variantDir.map { it.file(SKIP_FILE) })
            task.pendingFile.set(variantDir.map { it.file(PENDING_FILE) })
        }
        project.tasks.withType(Test::class.java).named { it == testTaskName }.configureEach { test ->
            test.mustRunAfter(selectTask)
        }
        return selectTask
    }

    fun applyToGraph(
        project: Project,
        adapter: ConsumerAdapter,
        graph: TaskExecutionGraph,
        showcaseVariants: List<String>,
    ) {
        val extension = project.extensions.getByType(ArkiveExtension::class.java)
        if (showcaseVariants.isEmpty() || !extension.incrementalRecording.get()) {
            return
        }
        val fullRunReason = fullRunReason(project, graph, extension)
        showcaseVariants.forEach { variant ->
            (project.tasks.findByName(fingerprintTaskName(variant)) as? FingerprintSourcesTask)
                ?.let { trackProjects(project, adapter, variant, it) }
            val selectTask = project.tasks.findByName(selectTaskName(variant)) as? SelectShotsTask
            val testTask = project.tasks.findByName(adapter.unitTestTaskName(variant)) as? Test
            if (selectTask != null) {
                testTask?.doFirst(ClearDirectoryAction(uiTreeDirectory(project, variant)))
            }
            when {
                selectTask == null -> Unit
                fullRunReason != null -> {
                    selectTask.forceFull.set(true)
                    selectTask.forceFullReason.set(fullRunReason)
                }
                else -> testTask?.jvmArgumentProviders?.add(SkipListArgumentProvider(selectTask.skipFile.get().asFile))
            }
        }
    }

    private fun trackProjects(project: Project, adapter: ConsumerAdapter, variant: String, task: FingerprintSourcesTask) {
        val projects = project.rootProject.allprojects
        task.excludedDirs.from(ProjectTrees.nestedProjectDirs(project.projectDir, projects.map { it.projectDir }))
        task.projectDirs.set(projects.associate { it.path to it.projectDir })
        task.buildDirs.from(projects.map { it.layout.buildDirectory.get().asFile })
        project.configurations.findByName(adapter.testRuntimeClasspathName(variant))?.let { configuration ->
            task.dependencyGraph.set(configuration.incoming.resolutionResult.rootComponent)
        }
    }

    private fun fullRunReason(project: Project, graph: TaskExecutionGraph, extension: ArkiveExtension): String? =
        when {
            !extension.uiTree.get() -> {
                project.logger.warn(
                    "Arkive: incrementalRecording needs uiTree — ${project.path} records everything " +
                        "until arkive { uiTree.set(true) }",
                )
                ShotSelection.NEEDS_UI_TREE
            }
            FULL_RUN_TASKS.mapNotNull(project.tasks::findByName).any(graph::hasTask) -> ShotSelection.FULL_RUN
            else -> null
        }

    private fun uiTreeDirectory(project: Project, variant: String): File =
        project.layout.buildDirectory.dir(UiTreeWiring.relativeDirectory(variant)).get().asFile

    private fun recordingConfig(extension: ArkiveExtension, variant: String, engineName: String) =
        RecordingConfig(
            variant = variant,
            engine = engineName,
            device = extension.roborazziOptions.device.get(),
            testApplication = extension.roborazziOptions.testApplication.get(),
            enableVariants = extension.enableVariants.get(),
            enablePreviewParameters = extension.enablePreviewParameters.get(),
            previewTheme = extension.previewTheme.get(),
            previewThemes = extension.previewThemes.get(),
            version = ArkiveVersion.current,
        )

    private fun rootBuildInputs(project: Project): List<Any> {
        val rootDir = project.rootDir
        val files = ROOT_FILES.map(rootDir::resolve)
        val buildLogic = ROOT_BUILD_LOGIC_DIRS.map { dir ->
            project.fileTree(rootDir.resolve(dir)) { tree -> tree.exclude(BUILD_LOGIC_EXCLUDES) }
        }
        return files + buildLogic
    }

    private fun testClasspathOutsideBuildDir(project: Project, testTaskName: String): FileCollection {
        val buildDir = project.layout.buildDirectory.get().asFile
        val testTask = project.tasks.findByName(testTaskName) as? Test ?: return project.files()
        return testTask.classpath.filter { !it.startsWith(buildDir) }
    }
}
