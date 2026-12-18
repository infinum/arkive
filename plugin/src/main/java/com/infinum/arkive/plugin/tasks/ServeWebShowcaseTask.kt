package com.infinum.arkive.plugin.tasks

import com.infinum.arkive.plugin.services.ShowcaseServer
import java.io.File
import java.net.BindException
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.api.tasks.options.Option

/**
 * Serves the aggregate showcase on localhost until the build is cancelled (Ctrl+C or the
 * IDE's stop button). Blocking by design: a server left running in the daemon would
 * outlive the build and hold the port. It serves what generateWebShowcase last built and
 * never regenerates (`./gradlew generateWebShowcase serveWebShowcase` does both).
 * The action never touches `project`, so the task works under the configuration cache.
 */
@UntrackedTask(because = "Serves files until stopped; never up-to-date")
internal abstract class ServeWebShowcaseTask : DefaultTask() {

    /** `<root build>/generated/arkive/showcase`; set at registration. */
    @get:Internal
    abstract val showcaseDirectory: DirectoryProperty

    // String, not Int: @Option does not convert to Property<Int>.
    @get:Input
    @get:Option(option = "port", description = "Port to serve on (default $DEFAULT_PORT)")
    abstract val port: Property<String>

    @TaskAction
    fun serve() {
        val dir = showcaseDirectory.get().asFile
        missingShowcaseMessage(dir)?.let { throw GradleException(it) }
        val server = ShowcaseServer(dir, requestedPort())
        val boundPort = start(server)
        try {
            logger.lifecycle("Arkive showcase: http://localhost:$boundPort/ (Ctrl+C to stop)")
            awaitCancellation()
        } finally {
            server.stop()
        }
    }

    private fun requestedPort(): Int =
        port.get().toIntOrNull()?.takeIf { it in VALID_PORTS }
            ?: throw GradleException("Invalid --port '${port.get()}': expected a number between 1 and 65535.")

    private fun start(server: ShowcaseServer): Int =
        try {
            server.start()
        } catch (e: BindException) {
            throw GradleException(
                "Port ${port.get()} is already in use — stop the other server or pass a different one: " +
                    "./gradlew $NAME --port 9000",
                e,
            )
        }

    private fun awaitCancellation() {
        try {
            while (!Thread.currentThread().isInterrupted) {
                Thread.sleep(POLL_MILLIS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    companion object {
        const val NAME = "serveWebShowcase"
        const val DESCRIPTION = "Serves the generated Arkive web showcase on localhost"
        const val DEFAULT_PORT = "8090"
        private const val POLL_MILLIS = 500L
        private val VALID_PORTS = 1..65_535
    }
}

/** Why the showcase in [showcaseDir] can't be served, or null when it can. */
internal fun missingShowcaseMessage(showcaseDir: File): String? =
    if (File(showcaseDir, "arkive-showcase.json").isFile) {
        null
    } else {
        "No Arkive showcase at ${showcaseDir.path} — run ./gradlew generateWebShowcase first " +
            "(or both: ./gradlew generateWebShowcase serveWebShowcase)."
    }
