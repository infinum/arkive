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

    /** Deletes every file in [outputDir] not named in [referencedNames]; returns how many. */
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

        // The output is rebuilt from this run's snapshots, so images of earlier runs (renamed
        // or removed components, the other engine's: Paparazzi names carry the test method,
        // Roborazzi's don't) can't pile up and ship. Goldens the showcase doesn't use are
        // still copied here; pruneUnreferenced drops them once the JSON exists. With nothing
        // to copy, the keep-previous fallback (GenerateShowcaseTask) still needs the
        // previous images.
        if (originalSnapshots.isNotEmpty()) {
            outputDir.deleteRecursively()
        }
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

    // The grab copies every Arkive golden, but the showcase only uses those of components
    // that still exist. Under snapshotRetention ALL, the golden of a renamed or removed
    // component stays in the golden directory for good and would ship with every showcase.
    // Only the output copy goes: the golden directory is retention's business.
    override fun pruneUnreferenced(outputDir: File, referencedNames: Set<String>): Int {
        val unreferenced = outputDir.listFiles()
            ?.filter { it.isFile && it.name !in referencedNames }
            .orEmpty()
        unreferenced.forEach { it.delete() }
        return unreferenced.size
    }
}
