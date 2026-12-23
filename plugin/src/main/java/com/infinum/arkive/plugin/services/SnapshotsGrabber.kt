package com.infinum.arkive.plugin.services

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.gradle.api.logging.Logger

/** A snapshot in the golden directory, with the path it gets in the showcase output. */
internal data class GrabbedSnapshot(
    val sourceFile: File,
    val relativePath: String,
)

internal interface SnapshotsGrabber {
    fun findSnapshots(outputDir: File): List<GrabbedSnapshot>

    fun copySnapshots(snapshots: List<GrabbedSnapshot>, outputDir: File)
}

// Only snapshots recorded by the generated Arkive test class are grabbed (and later
// subject to retention cleanup) — a consumer's own Paparazzi goldens are never touched.
private const val ARKIVE_SNAPSHOT_PREFIX = "com.infinum.arkive_"

/**
 * Finds Arkive-recorded goldens in the engine's snapshot directory and copies the chosen
 * ones out. Where that directory lives differs per project flavor, so the path (relative
 * to the module dir) comes from the ConsumerAdapter through the task.
 */
internal class SnapshotsGrabberImpl(
    private val snapshotsDir: File,
    private val logger: Logger,
) : SnapshotsGrabber {

    override fun findSnapshots(outputDir: File): List<GrabbedSnapshot> {
        // The walk is recursive but the copy is flat (the web template resolves images by
        // basename) — two same-named files in different subdirectories would silently
        // clobber each other, so collisions are surfaced loudly.
        val seenNames = mutableSetOf<String>()
        return snapshotsDir
            .walkTopDown()
            .filter {
                it.isFile &&
                    it.extension.equals("png", ignoreCase = true) &&
                    it.name.startsWith(ARKIVE_SNAPSHOT_PREFIX)
            }
            .map { snapshot ->
                if (!seenNames.add(snapshot.name)) {
                    logger.warn(
                        "Arkive: duplicate snapshot filename '${snapshot.name}' — " +
                            "'${snapshot.absolutePath}' overwrites a previously grabbed copy",
                    )
                }
                GrabbedSnapshot(
                    sourceFile = snapshot,
                    relativePath = "${outputDir.name}${File.separatorChar}${snapshot.name}",
                )
            }
            .toList()
    }

    // Copies over what an earlier run left and deletes nothing: until the new JSON is
    // written, every file the previous one names must still exist (a run can fail in
    // between, or keep the previous showcase). The task prunes the leftovers afterwards.
    override fun copySnapshots(snapshots: List<GrabbedSnapshot>, outputDir: File) {
        outputDir.mkdirs()
        logger.warn("Copying ${snapshots.size} snapshot(s) to ${outputDir.absolutePath}")
        snapshots.forEach { snapshot ->
            Files.copy(
                snapshot.sourceFile.toPath(),
                File(outputDir, snapshot.sourceFile.name).toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
