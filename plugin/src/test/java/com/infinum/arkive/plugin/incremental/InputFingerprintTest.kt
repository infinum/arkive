package com.infinum.arkive.plugin.incremental

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InputFingerprintTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun write(root: File, path: String, text: String): File =
        File(root, path).apply {
            parentFile.mkdirs()
            writeText(text)
        }

    @Test
    fun excludedAndHiddenDirsAreNotHashed() {
        val module = folder.newFolder("module")
        write(module, "src/main/Card.kt", "a")
        write(module, "build/out.txt", "b")
        write(module, "src/test/snapshots/shot.png", "c")
        write(module, ".gradle/state.bin", "d")

        val keys = InputFingerprint.of(
            moduleDir = module,
            excludedDirs = listOf(File(module, "build"), File(module, "src/test/snapshots")),
            extraFiles = emptyList(),
        ).keys

        assertEquals(setOf("src/main/Card.kt"), keys)
    }

    @Test
    fun contentChangeChangesHash() {
        val module = folder.newFolder("module")
        val file = write(module, "src/Card.kt", "one")

        val before = InputFingerprint.of(module, emptyList(), emptyList())
        file.writeText("two")
        val after = InputFingerprint.of(module, emptyList(), emptyList())

        assertNotEquals(before.getValue("src/Card.kt"), after.getValue("src/Card.kt"))
        assertTrue(before.getValue("src/Card.kt").matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun classpathIsOneKeyThatIgnoresEntryPaths() {
        val jar = write(folder.root, "cache-a/dep.jar", "jar")
        val movedJar = write(folder.root, "cache-b/dep.jar", "jar")
        val dir = write(folder.root, "classes/a/B.class", "bytes").parentFile.parentFile

        val before = InputFingerprint.classpath(listOf(jar, dir))
        val moved = InputFingerprint.classpath(listOf(dir, movedJar))

        assertEquals(setOf("classpath:content"), before.keys)
        assertEquals(before, moved)
    }

    @Test
    fun classpathContentChangeChangesTheKey() {
        val jar = write(folder.root, "libs/dep.jar", "one")

        val before = InputFingerprint.classpath(listOf(jar))
        jar.writeText("two")

        assertNotEquals(before, InputFingerprint.classpath(listOf(jar)))
    }

    @Test
    fun extraFilesAreKeyedRelativeToModuleParent() {
        val module = folder.newFolder("module")
        val extra = write(folder.root, "buildSrc/Card.kt", "x")

        val keys = InputFingerprint.of(module, emptyList(), listOf(extra)).keys

        assertEquals(setOf("extra:buildSrc/Card.kt"), keys)
    }

    @Test
    fun missingClasspathEntryIsIgnored() {
        val jar = write(folder.root, "libs/dep.jar", "jar")

        assertEquals(
            InputFingerprint.classpath(listOf(jar)),
            InputFingerprint.classpath(listOf(jar, File(folder.root, "nope.jar"))),
        )
    }

    @Test
    fun classpathDirectoryHashChangesWithContents() {
        val dir = folder.newFolder("classes")
        val file = write(dir, "A.class", "1")

        val before = InputFingerprint.classpath(listOf(dir))
        file.writeText("2")
        val after = InputFingerprint.classpath(listOf(dir))

        assertNotEquals(before.values.single(), after.values.single())
    }
}
