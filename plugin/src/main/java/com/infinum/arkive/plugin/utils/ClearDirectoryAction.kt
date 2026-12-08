package com.infinum.arkive.plugin.utils

import java.io.File
import org.gradle.api.Action
import org.gradle.api.Task

internal class ClearDirectoryAction(private val directory: File) : Action<Task> {

    override fun execute(task: Task) {
        directory.deleteRecursively()
    }
}
