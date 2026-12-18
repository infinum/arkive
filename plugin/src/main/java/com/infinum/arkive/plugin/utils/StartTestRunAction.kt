package com.infinum.arkive.plugin.utils

import java.io.File
import java.util.UUID
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task

internal class StartTestRunAction(private val directory: File) : Action<Task> {

    override fun execute(task: Task) {
        if (!directory.deleteRecursively()) {
            throw GradleException("Arkive: could not clear ${directory.absolutePath} before recording")
        }
        directory.mkdirs()
        directory.resolve(MARKER).writeText(UUID.randomUUID().toString())
    }

    companion object {
        private const val MARKER = "test-run.txt"

        fun read(directory: File): String? =
            directory.resolve(MARKER).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    }
}
