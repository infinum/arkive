package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.toJson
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

    @get:Internal
    abstract val moduleDir: DirectoryProperty

    @get:Internal
    abstract val excludedDirs: ConfigurableFileCollection

    @get:Internal
    abstract val extraFiles: ConfigurableFileCollection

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
        val fingerprint = InputFingerprint.of(
            moduleDir = moduleDir.get().asFile,
            excludedDirs = excludedDirs.files.toList(),
            extraFiles = extraFiles.files.toList(),
        ) + InputFingerprint.classpath(testClasspath.files.toList())
        pending.writeText(toJson(IncrementalState(config.get(), fingerprint, emptyMap())))
        if (forceFull.get()) {
            return Selection.All(forceFullReason.get())
        }
        return ShotSelection.fromState(
            stateFile = stateFile.get().asFile,
            config = config.get(),
            current = fingerprint,
            attributable = ShotSelection.attributableFileNames(sourceFilesJson.get().asFile),
        )
    }

    companion object {
        const val NAME = "selectShots"
        const val DESCRIPTION = "Selects the components incremental recording keeps from the previous showcase"
        const val DIRECTORY = "arkive/incremental"
    }
}
