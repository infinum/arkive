package com.infinum.arkive.plugin.utils

import com.infinum.arkive.plugin.incremental.ShotSelection
import java.io.File
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider

internal class SkipListArgumentProvider(
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    val skipFile: File,
) : CommandLineArgumentProvider {

    override fun asArguments(): Iterable<String> =
        listOf("-D${ShotSelection.SKIP_PROPERTY}=${skipFile.absolutePath}")
}
