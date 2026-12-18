package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.metadata.fromJson
import com.infinum.arkive.metadata.model.ArkiveModule
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.ShowcaseItem
import com.infinum.arkive.metadata.toJson
import com.infinum.arkive.plugin.extensions.SnapshotRetention
import com.infinum.arkive.plugin.generators.ShowcaseGeneratorImpl
import com.infinum.arkive.plugin.incremental.MergeResult
import com.infinum.arkive.plugin.incremental.ShowcaseMerger
import com.infinum.arkive.plugin.incremental.componentFiles
import com.infinum.arkive.plugin.incremental.treeFiles
import com.infinum.arkive.plugin.services.GrabbedSnapshot
import com.infinum.arkive.plugin.services.KSPMetaDataLoader
import com.infinum.arkive.plugin.services.SnapshotsGrabberImpl
import com.infinum.arkive.plugin.services.UiTreeGrabber
import com.infinum.arkive.plugin.utils.ArkiveVersion
import com.infinum.arkive.plugin.utils.StartTestRunAction
import com.infinum.arkive.plugin.writers.ShowcaseWriterImpl
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTree
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SkipWhenEmpty
import org.gradle.api.tasks.SourceTask
import org.gradle.api.tasks.TaskAction

// Everything the action needs is captured as task properties at registration — the
// action never touches `project`, so the task serializes under the configuration cache.
@CacheableTask
internal abstract class GenerateShowcaseTask : SourceTask() {

    /** `<build>/generated/arkive/showcase`; set at registration. */
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /** The module directory (golden dir parent); set at registration. */
    @get:Internal
    abstract val moduleDirectory: DirectoryProperty

    /** The module build directory (KSP output parent); set at registration. */
    @get:Internal
    abstract val buildDir: DirectoryProperty

    // Required to invalidate the task on version updates.
    @Suppress("unused")
    @get:Input
    val pluginVersion: String = ArkiveVersion.current

    @get:Input
    var variant = ""

    /** Path-derived module name (bare project names collide in nested layouts). */
    @get:Input
    var moduleName = ""

    /** KSP-generated resources dir, relative to the build dir; set from the ConsumerAdapter. */
    @get:Input
    var kspResourcesPath = ""

    /** Paparazzi's golden dir, relative to the module dir; set from the ConsumerAdapter. */
    @get:Input
    var snapshotsPath = ""

    @get:Input
    var designFileKey = ""

    /** Skin names in declaration order (the first is the default); empty without skins. */
    @get:Input
    var skins: List<String> = emptyList()

    @get:Input
    var snapshotRetention = SnapshotRetention.NONE.name

    /** The test JVM's UI-tree dir for this variant, relative to the build dir; from UiTreeWiring. */
    @get:Input
    var uiTreePath = ""

    /**
     * With `uiTree` off, trees an earlier enabled run left on disk are ignored — the showcase
     * then carries no uiTreePath at all.
     */
    @get:Input
    var uiTreeEnabled = true

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val skipFile: RegularFileProperty

    @get:Internal
    abstract val pendingFile: RegularFileProperty

    @get:Internal
    abstract val stateFile: RegularFileProperty

    init {
        outputs.doNotCacheIf("incremental merge reads previous output") { task ->
            (task as GenerateShowcaseTask).pendingFile.orNull?.asFile?.isFile == true
        }
    }

    // NOTE: the engine's record-task dependency is wired at registration (ArkivePlugin.
    // addTaskWithVariant). Never register listeners from this class's init — tasks can
    // be realized lazily from guarded contexts (e.g. findByName inside a projectsEvaluated
    // callback when several modules apply the plugin), where that is illegal.

    @TaskAction
    fun doOnRun() {
        val outputDir = outputDirectory.get().asFile
        val skipped = skippedIds()
        val snapshotsGrabber = SnapshotsGrabberImpl(
            snapshotsDir = moduleDirectory.get().asFile.resolve(snapshotsPath),
            logger = logger,
        )
        val metadataLoader = KSPMetaDataLoader(buildDir.get().asFile, kspResourcesPath)
        val writer = ShowcaseWriterImpl()

        val imagesDir = outputDirectory.get().dir(IMAGES_OUTPUT_PATH).asFile
        val grabbed = snapshotsGrabber.findSnapshots(imagesDir)

        logger.warn("Loading metadata for variant: $variant")
        val metadata = metadataLoader.loadMetaData()
        val currentIds = metadata.components.map { it.id }

        // Under snapshotRetention NONE this task CONSUMES the goldens it grabs — so on a
        // re-run where the recording task was up-to-date (nothing new recorded), the
        // golden directory is legitimately empty. Regenerating from zero snapshots would
        // overwrite a perfectly good showcase with an empty one; keep the previous output.
        val previousOutput = outputDir.resolve(ARKIVE_SHOWCASE_FILE_NAME)
        val uiTreeDir = buildDir.get().asFile.resolve(uiTreePath)
        val uiTreeGrabber = UiTreeGrabber(uiTreeDir)
        val uiTrees = if (uiTreeEnabled) uiTreeGrabber.available() else emptyMap()
        val testRun = StartTestRunAction.read(uiTreeDir)
        if (keepsPreviousOutput(grabbed.isEmpty(), previousOutput, currentIds, skipped, testRun)) {
            return
        }
        invalidateState()

        val freshItems = showcaseGenerator(skipped).generateShowcase(
            grabbed.map { it.relativePath },
            metadata,
            uiTreeGrabber.relativePaths(uiTrees),
        )
        val merged = ShowcaseMerger.merge(
            fresh = freshItems,
            previous = previousItems(previousOutput),
            skipped = skipped,
            current = metadata.components,
        )

        // Per-component resilience must not compound into a silent total failure: if the
        // processor collected components but not a single snapshot matched, recording
        // broke wholesale (theme, engine/AGP mismatch, OOM in the test JVM) and an empty
        // showcase would sail through CI and deploy. Fail loudly instead.
        if (metadata.components.isNotEmpty() && merged.items.isEmpty()) {
            throw GradleException(
                "Arkive: recording produced no usable snapshot for any of the " +
                    "${metadata.components.size} collected component(s) — the showcase " +
                    "would be empty. Recording likely failed wholesale; re-run the test " +
                    "task with --info for the per-component crash messages.",
            )
        }

        val keptIds = ShowcaseMerger.keptIds(merged, skipped)
        val reshotItems = merged.items.filter { it.component.id !in keptIds }
        val reshotPaths = ShowcaseMerger.referencedPaths(reshotItems)
        snapshotsGrabber.copySnapshots(grabbed.filter { it.relativePath in reshotPaths }, imagesDir)
        val pairedTrees = uiTreeGrabber.copyReferenced(reshotItems, uiTrees, outputDir)
        logger.info("Arkive: paired $pairedTrees ui tree(s) with the showcase")
        applyRetention(grabbed, merged.items)
        writer.write(
            outputDir = outputDir,
            module = ArkiveModule(moduleName, merged.items, designFileKey.takeIf { it.isNotEmpty() }, skins),
        )
        ShowcaseMerger.pruneUnreferenced(outputDir, merged.items)

        logger.warn("Showcase written to ${previousOutput.absolutePath}")
        promoteState(merged, keptIds, reshotItems, outputDir, testRun)
    }

    private fun keepsPreviousOutput(
        grabbedEmpty: Boolean,
        previousOutput: File,
        currentIds: List<String>,
        skipped: Set<String>,
        testRun: String?,
    ): Boolean {
        val keep = ShowcaseMerger.shouldKeepPreviousOutput(
            grabbedEmpty = grabbedEmpty,
            previousExists = previousOutput.exists(),
            currentIds = currentIds,
            skipped = skipped,
            testRanAgain = testRun == null || testRun != readState(pendingFile.orNull?.asFile)?.testRun,
        )
        if (keep) {
            logger.warn(
                "Arkive: no new snapshots to consume — keeping the previously generated " +
                    "showcase at ${previousOutput.absolutePath}",
            )
        }
        return keep
    }

    private fun showcaseGenerator(skipped: Set<String>) =
        ShowcaseGeneratorImpl(
            onMissingSnapshot = { id ->
                if (id !in skipped) {
                    logger.warn("Arkive: no snapshot recorded for component '$id' — excluded from the showcase")
                }
            },
            onMalformedVariant = { snapshot ->
                logger.warn("Arkive: unrecognized variant snapshot name '$snapshot' — skipped")
            },
        )

    private fun skippedIds(): Set<String> =
        skipFile.orNull?.asFile
            ?.takeIf { it.isFile }
            ?.readLines()
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            .orEmpty()

    private fun previousItems(showcase: File): List<ShowcaseItem> {
        val items = runCatching { fromJson<ArkiveModule>(showcase.readText()).items }.getOrDefault(emptyList())
        return ShowcaseMerger.intactItems(showcase.parentFile, items)
    }

    private fun promoteState(
        merged: MergeResult,
        keptIds: Set<String>,
        reshotItems: List<ShowcaseItem>,
        outputDir: File,
        testRun: String?,
    ) {
        val state = stateFile.orNull?.asFile ?: return
        val promoted = ShowcaseMerger.promotedState(
            pending = readState(pendingFile.orNull?.asFile),
            merge = merged,
            keptIds = keptIds,
            freshFiles = componentFiles(reshotItems) { path -> treeFiles(outputDir.resolve(path)) },
            testRun = testRun,
        )
        if (promoted != null) {
            state.parentFile.mkdirs()
            state.writeText(toJson(promoted))
            return
        }
        state.delete()
        if (merged.missingSkipped.isNotEmpty()) {
            logger.warn("Arkive: showcase incomplete — next run re-records everything")
        }
    }

    private fun invalidateState() {
        val state = stateFile.orNull?.asFile ?: return
        try {
            Files.deleteIfExists(state.toPath())
        } catch (e: IOException) {
            throw GradleException("Arkive: could not delete ${state.absolutePath} before changing the showcase", e)
        }
    }

    private fun readState(file: File?): IncrementalState? =
        file?.takeIf { it.isFile }?.let { runCatching { fromJson<IncrementalState>(it.readText()) }.getOrNull() }

    /**
     * Decides which recorded snapshots survive in Paparazzi's golden directory after the
     * showcase has taken its copies. Base vs variant is determined from the generated
     * showcase items — not filename heuristics.
     */
    private fun applyRetention(grabbed: List<GrabbedSnapshot>, items: List<ShowcaseItem>) {
        val retention = SnapshotRetention.valueOf(snapshotRetention)
        val removed = when (retention) {
            SnapshotRetention.ALL -> emptyList()
            SnapshotRetention.NONE -> grabbed
            SnapshotRetention.BASE -> {
                val basePaths = items.map { it.snapshotPath }.toSet()
                grabbed.filter { it.relativePath !in basePaths }
            }
        }
        removed.forEach { it.sourceFile.delete() }
        if (removed.isNotEmpty()) {
            logger.warn(
                "Arkive: removed ${removed.size} consumed snapshot(s) from the golden directory " +
                    "(snapshotRetention = $retention)",
            )
        }
    }

    // RELATIVE: cache keys must not embed machine-specific absolute paths, or the build
    // cache can never hit across machines/checkouts.
    @InputFiles
    @SkipWhenEmpty
    @PathSensitive(PathSensitivity.RELATIVE)
    override fun getSource(): FileTree =
        super.getSource()

    companion object {
        const val GROUP = "arkive"
        const val NAME = "generateShowcase"
        const val DESCRIPTION = "Generates arkive showcase json file"
        val FD_GENERATED = "generated${File.separatorChar}arkive${File.separatorChar}showcase"
        const val IMAGES_OUTPUT_PATH = "images"
        const val ARKIVE_SHOWCASE_FILE_NAME = "arkive-showcase.json"
    }
}
