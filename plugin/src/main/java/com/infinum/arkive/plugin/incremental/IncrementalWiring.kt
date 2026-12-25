package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.plugin.consumers.ConsumerAdapter
import com.infinum.arkive.plugin.extensions.ArkiveExtension
import com.infinum.arkive.plugin.tasks.FingerprintSourcesTask
import com.infinum.arkive.plugin.tasks.GenerateShowcaseTask
import com.infinum.arkive.plugin.tasks.SelectShotsTask
import com.infinum.arkive.plugin.uitree.UiTreeWiring
import com.infinum.arkive.plugin.utils.ArkiveVersion
import com.infinum.arkive.plugin.utils.SkipListArgumentProvider
import com.infinum.arkive.plugin.utils.StartTestRunAction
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
        project.tasks.withType(FingerprintSourcesTask::class.java).configureEach { it.shouldRunAfter(deletes) }
        project.rootProject.allprojects { other ->
            other.tasks.configureEach { task ->
                if (task !is FingerprintSourcesTask && task !is Delete) {
                    task.mustRunAfter(fingerprints)
                }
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
            task.rootDir.set(project.rootDir)
            task.sourcesFile.set(variantDir.map { it.file(FingerprintSourcesTask.FILE) })
        }
        val selectTask = project.tasks.register(selectTaskName(variant), SelectShotsTask::class.java) { task ->
            task.group = GenerateShowcaseTask.GROUP
            task.description = SelectShotsTask.DESCRIPTION
            task.dependsOn(fingerprintTask)
            task.incrementalEnabled.set(extension.incrementalRecording)
            task.config.set(project.provider { recordingConfig(extension, variant, engineName.get()).key() })
            task.snapshotRetention.set(extension.snapshotRetention.map { it.name })
            task.goldenDir.set(project.layout.projectDirectory.dir(adapter.snapshotsPath()))
            task.showcaseDir.set(buildDirectory.dir(GenerateShowcaseTask.FD_GENERATED))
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
        val uiTree = extension.uiTree.get()
        if (!uiTree) {
            project.logger.warn(
                "Arkive: incrementalRecording needs uiTree — ${project.path} records everything " +
                    "until arkive { uiTree.set(true) }",
            )
        }
        val fullRunReason = ShotSelection.fullRunReason(
            uiTree = uiTree,
            fullRunTaskInGraph = FULL_RUN_TASKS.mapNotNull(project.tasks::findByName).any(graph::hasTask),
            showcaseVariants = showcaseVariants.size,
        )
        showcaseVariants.forEach { variant ->
            (project.tasks.findByName(fingerprintTaskName(variant)) as? FingerprintSourcesTask)
                ?.let { trackProjects(project, adapter, variant, it) }
            val selectTask = project.tasks.findByName(selectTaskName(variant)) as? SelectShotsTask
            val testTask = project.tasks.findByName(adapter.unitTestTaskName(variant)) as? Test
            if (selectTask != null) {
                testTask?.doFirst(StartTestRunAction(uiTreeDirectory(project, variant)))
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
        task.declaredDependencies.set(projects.associate { it.path to ProjectTrees.declaredProjectPaths(it).toList() })
        task.buildDirs.from(projects.map { it.layout.buildDirectory.get().asFile })
        task.includedBuildDirs.from(project.gradle.includedBuilds.map { it.projectDir })
        project.configurations.findByName(adapter.testRuntimeClasspathName(variant))?.let { configuration ->
            task.dependencyGraph.set(configuration.incoming.resolutionResult.rootComponent)
        }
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
            snapshotRetention = extension.snapshotRetention.get().name,
            version = ArkiveVersion.current,
        )

    private fun testClasspathOutsideBuildDir(project: Project, testTaskName: String): FileCollection {
        val buildDir = project.layout.buildDirectory.get().asFile
        val testTask = project.tasks.findByName(testTaskName) as? Test ?: return project.files()
        return testTask.classpath.filter { !it.startsWith(buildDir) }
    }
}
