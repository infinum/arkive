package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.SourceFiles
import com.infinum.arkive.metadata.toJson
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShotSelectionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fingerprint = mapOf("src/main/Card.kt" to "1")

    private fun stateFile(content: String?): File =
        temp.root.resolve("state.json").also { file -> content?.let(file::writeText) }

    @Test
    fun configKeyJoinsEveryInputInOrder() {
        val config = RecordingConfig(
            variant = "uatDebug",
            engine = "roborazzi",
            device = "w411dp",
            testApplication = "com.app.TestApp",
            enableVariants = true,
            enablePreviewParameters = false,
            previewTheme = "com.app.Theme",
            previewThemes = linkedMapOf("forest" to "com.app.Forest", "sunset" to "com.app.Sunset"),
            version = "1.2.3",
        )
        assertEquals(
            "uatDebug|roborazzi|w411dp|com.app.TestApp|true|false|com.app.Theme|" +
                "{forest=com.app.Forest, sunset=com.app.Sunset}|1.2.3",
            config.key(),
        )
    }

    @Test
    fun missingStateIsNoPreviousState() {
        assertEquals(
            Selection.All("no previous state"),
            ShotSelection.fromState(stateFile(null), "cfg", fingerprint, setOf("Card.kt")),
        )
    }

    @Test
    fun corruptStateIsUnreadable() {
        assertEquals(
            Selection.All("state unreadable"),
            ShotSelection.fromState(stateFile("{not json"), "cfg", fingerprint, setOf("Card.kt")),
        )
    }

    @Test
    fun readableStateIsSelectedFrom() {
        val state = IncrementalState("cfg", fingerprint, mapOf("a" to listOf("Card.kt")))
        assertEquals(
            Selection.Skip(setOf("a")),
            ShotSelection.fromState(stateFile(toJson(state)), "cfg", fingerprint, setOf("Card.kt")),
        )
    }

    @Test
    fun sourcesFingerprintIsRead() {
        val file = temp.newFile("sources.json").apply { writeText(toJson(fingerprint)) }
        assertEquals(fingerprint, ShotSelection.readSources(file))
    }

    @Test
    fun missingOrCorruptSourcesFingerprintFails() {
        val corrupt = temp.newFile("corrupt.json").apply { writeText("[") }
        assertThrows(IOException::class.java) { ShotSelection.readSources(temp.root.resolve("missing.json")) }
        assertThrows(IOException::class.java) { ShotSelection.readSources(corrupt) }
    }

    @Test
    fun sourceFilesAreRead() {
        val file = temp.newFile("source_files.json").apply {
            writeText(toJson(SourceFiles(listOf("Card.kt", "Screen.kt"))))
        }
        assertEquals(setOf("Card.kt", "Screen.kt"), ShotSelection.attributableFileNames(file))
    }

    @Test
    fun missingOrCorruptSourceFilesAttributeNothing() {
        val corrupt = temp.newFile("corrupt.json").apply { writeText("[") }
        assertEquals(emptySet<String>(), ShotSelection.attributableFileNames(temp.root.resolve("missing.json")))
        assertEquals(emptySet<String>(), ShotSelection.attributableFileNames(corrupt))
    }

    @Test
    fun skipListIsSortedOneIdPerLine() {
        assertEquals("a\nb\n", ShotSelection.skipList(Selection.Skip(setOf("b", "a"))))
    }

    @Test
    fun recordingEverythingSkipsNothing() {
        assertEquals("", ShotSelection.skipList(Selection.All("no previous state")))
        assertEquals("", ShotSelection.skipList(Selection.Skip(emptySet())))
    }

    @Test
    fun messageCountsKeptComponents() {
        assertEquals(
            "Arkive: incremental recording — 2 component(s) kept, re-recording the rest",
            ShotSelection.message(Selection.Skip(setOf("a", "b"))),
        )
    }

    @Test
    fun messageNamesTheReasonForRecordingEverything() {
        assertEquals(
            "Arkive: incremental recording — re-recording everything (configuration changed)",
            ShotSelection.message(Selection.All("configuration changed")),
        )
    }

    @Test
    fun fingerprintFailureRecordsEverything() {
        assertEquals(
            Selection.All("fingerprint failed: gone.kt"),
            ShotSelection.fingerprintFailed(IOException("gone.kt")),
        )
    }
}
