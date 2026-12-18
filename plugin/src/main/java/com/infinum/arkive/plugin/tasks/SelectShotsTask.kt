package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.toJson
import com.infinum.arkive.plugin.incremental.Goldens
import com.infinum.arkive.plugin.incremental.InputFingerprint
import com.infinum.arkive.plugin.incremental.Selection
import com.infinum.arkive.plugin.incremental.ShotSelection
import java.io.File
import java.io.IOException
import java.io.UncheckedIOException
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Compares the inputs against the previous recording's state on every run")
internal abstract class SelectShotsTask : DefaultTask() {

    @get:Input
    abstract val incrementalEnabled: Property<Boolean>

    @get:Input
    abstract val forceFull: Property<Boolean>

    @get:Internal
    abstract val forceFullReason: Property<String>

    @get:Input
    abstract val config: Property<String>

    @get:Input
    abstract val snapshotRetention: Property<String>

    @get:Internal
    abstract val goldenDir: DirectoryProperty

    @get:Internal
    abstract val showcaseDir: DirectoryProperty

    @get:Internal
    abstract val sourcesFile: RegularFileProperty

    @get:Classpath
    abstract val testClasspath: ConfigurableFileCollection

    @get:Internal
    abstract val sourceFilesJson: RegularFileProperty

    @get:Internal
    abstract val stateFile: RegularFileProperty

    @get:OutputFile
    abstract val skipFile: RegularFileProperty

    @get:OutputFile
    abstract val pendingFile: RegularFileProperty

    init {
        forceFull.convention(false)
        forceFullReason.convention("")
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun select() {
        val skip = skipFile.get().asFile
        val pending = pendingFile.get().asFile
        if (!incrementalEnabled.get()) {
            stateFile.get().asFile.delete()
            pending.delete()
            skip.writeText("")
            return
        }
        val selection = try {
            selectAndWritePending(pending)
        } catch (e: IOException) {
            discardState(pending, e)
        } catch (e: UncheckedIOException) {
            discardState(pending, e)
        }
        skip.writeText(ShotSelection.skipList(selection))
        logger.warn(ShotSelection.message(selection))
    }

    private fun discardState(pending: File, error: Exception): Selection {
        pending.delete()
        stateFile.get().asFile.delete()
        return ShotSelection.fingerprintFailed(error)
    }

    private fun selectAndWritePending(pending: File): Selection {
        val sources = ShotSelection.readSources(sourcesFile.get().asFile)
        val fingerprint = (sources + InputFingerprint.classpath(testClasspath.files.toList())).toSortedMap()
        val decision = ShotSelection.decide(
            stateFile = stateFile.get().asFile,
            current = IncrementalState(config.get(), fingerprint, emptyMap()),
            attributable = ShotSelection.attributableFiles(sourceFilesJson.get().asFile),
            forceFullReason = forceFullReason.get().takeIf { forceFull.get() },
            goldens = goldens(),
        )
        pending.writeText(toJson(decision.pending))
        return decision.selection
    }

    private fun goldens(): Goldens {
        val retention = snapshotRetention.get()
        if (retention == ShotSelection.NO_RETENTION) {
            return Goldens(retention, emptyList())
        }
        val files = goldenDir.get().asFile.walkTopDown().filter { it.isFile }.toList()
        val showcase = showcaseDir.get().asFile
        val items = ShotSelection.showcaseItems(showcase.resolve(GenerateShowcaseTask.ARKIVE_SHOWCASE_FILE_NAME))
        return Goldens(retention, files.map { it.name }, ShotSelection.idsWithChangedGoldens(files, showcase, items))
    }

    companion object {
        const val NAME = "selectShots"
        const val DESCRIPTION = "Selects the components incremental recording keeps from the previous showcase"
        const val DIRECTORY = "arkive/incremental"
    }
}
