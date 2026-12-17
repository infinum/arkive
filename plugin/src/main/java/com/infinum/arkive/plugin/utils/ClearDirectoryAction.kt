package com.infinum.arkive.plugin.utils

import java.io.File
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task

internal class ClearDirectoryAction(private val directory: File) : Action<Task> {

    override fun execute(task: Task) {
        if (!directory.deleteRecursively()) {
            throw GradleException("Arkive: could not clear ${directory.absolutePath} before recording")
        }
    }
}
