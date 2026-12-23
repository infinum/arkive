package com.infinum.arkive.plugin.services

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.gradle.api.logging.Logger

/** A snapshot copied into the showcase output, with its origin in the golden directory. */
internal data class GrabbedSnapshot(
    val sourceFile: File,
    val relativePath: String,
)

internal interface SnapshotsGrabber {
    fun grabSnapshots(outputDir: File): List<GrabbedSnapshot>

    /** Deletes every file in [outputDir] not named in [referencedNames]; returns how many it deleted. */
    fun pruneUnreferenced(outputDir: File, referencedNames: Set<String>): Int
}

// Only snapshots recorded by the generated Arkive test class are grabbed (and later
// subject to retention cleanup) — a consumer's own Paparazzi goldens are never touched.
private const val ARKIVE_SNAPSHOT_PREFIX = "com.infinum.arkive_"

/**
 * Copies Arkive-recorded goldens out of Paparazzi's snapshot directory. Where that
 * directory lives differs per project flavor, so the path (relative to the module dir)
 * comes from the ConsumerAdapter through the task.
 */
internal class SnapshotsGrabberImpl(
    private val snapshotsDir: File,
    private val logger: Logger,
) : SnapshotsGrabber {

    override fun grabSnapshots(outputDir: File): List<GrabbedSnapshot> {
        val originalSnapshots = snapshotsDir
            .walkTopDown()
            .filter {
                it.isFile &&
                    it.extension.equals("png", ignoreCase = true) &&
                    it.name.startsWith(ARKIVE_SNAPSHOT_PREFIX)
            }
            .toList()

        // Copies over what an earlier run left and deletes nothing: until the new JSON is
        // written, every file the previous one names must still exist (a run can fail in
        // between, or keep the previous showcase). Only the files, not their content: a
        // failed run can leave the previous JSON showing newer images of the same name.
        // pruneUnreferenced drops the leftovers afterwards.
        outputDir.mkdirs()

        logger.warn("Copying ${originalSnapshots.size} snapshot(s) to ${outputDir.absolutePath}")

        // The walk is recursive but the copy is flat (the web template resolves images by
        // basename) — two same-named files in different subdirectories would silently
        // clobber each other, so collisions are surfaced loudly.
        val seenNames = mutableSetOf<String>()
        return originalSnapshots.map { snapshot ->
            if (!seenNames.add(snapshot.name)) {
                logger.warn(
                    "Arkive: duplicate snapshot filename '${snapshot.name}' — " +
                        "'${snapshot.absolutePath}' overwrites a previously grabbed copy",
                )
            }
            val destinationFile = File(outputDir, snapshot.name)
            Files.copy(snapshot.toPath(), destinationFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            GrabbedSnapshot(
                sourceFile = snapshot,
                relativePath = "${outputDir.name}${File.separatorChar}${snapshot.name}",
            )
        }
    }

    // Two kinds of images would otherwise pile up and ship: those of earlier runs (renamed
    // or removed components, the other engine's: Paparazzi names carry the test method,
    // Roborazzi's don't), and fresh copies of goldens the showcase doesn't use. The grab
    // takes every Arkive golden, and under snapshotRetention ALL a renamed or removed
    // component's golden stays in the golden directory for good. Only the output copy goes:
    // the golden directory is retention's business.
    override fun pruneUnreferenced(outputDir: File, referencedNames: Set<String>): Int {
        val (deleted, undeletable) = outputDir.listFiles()
            ?.filter { it.isFile && it.name !in referencedNames }
            .orEmpty()
            .partition { it.delete() }
        if (undeletable.isNotEmpty()) {
            logger.warn(
                "Arkive: couldn't delete ${undeletable.size} image(s) the showcase doesn't use " +
                    "from ${outputDir.absolutePath}",
            )
        }
        return deleted.size
    }
}
