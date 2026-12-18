package com.infinum.arkive.composeutils

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArkiveShotSelectionTest {

    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun clearProperty() {
        System.clearProperty(SKIP_PROPERTY)
    }

    @Test
    fun parsesOneIdPerLine() =
        assertEquals(setOf("com-app-a", "com-app-b"), ArkiveShotSelection.parse("com-app-a\n\ncom-app-b\n"))

    @Test
    fun listedIdsAreSkippedWhenTheSkipFileExists() {
        val skip = temp.newFile("skip.txt").apply { writeText("com-app-a\n") }
        System.setProperty(SKIP_PROPERTY, skip.absolutePath)

        assertTrue(ArkiveShotSelection.isSkipped("com-app-a"))
        assertFalse(ArkiveShotSelection.isSkipped("com-app-b"))
    }

    @Test
    fun nothingIsSkippedWhenTheSkipFileIsMissing() {
        System.setProperty(SKIP_PROPERTY, File(temp.root, "missing.txt").absolutePath)

        assertFalse(ArkiveShotSelection.isSkipped("com-app-a"))
    }

    private companion object {
        const val SKIP_PROPERTY = "arkive.selection.skip"
    }
}
