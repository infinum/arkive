package com.infinum.arkive.plugin.tasks

import java.io.File
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServeWebShowcaseTaskTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun missingShowcaseNamesTheGenerateTask() {
        val dir = folder.newFolder("showcase")

        val message = missingShowcaseMessage(dir)

        assertTrue(message!!.contains("generateWebShowcase"))
        assertTrue(message.contains(dir.path))
    }

    @Test
    fun presentShowcaseHasNoMessage() {
        val dir = folder.newFolder("showcase")
        File(dir, "arkive-showcase.json").writeText("{}")

        assertNull(missingShowcaseMessage(dir))
    }
}
