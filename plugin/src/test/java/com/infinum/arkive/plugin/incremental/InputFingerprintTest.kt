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
            extraBase = folder.root,
            dependencies = emptyList(),
        ).keys

        assertEquals(setOf("src/main/Card.kt"), keys)
    }

    @Test
    fun contentChangeChangesHash() {
        val module = folder.newFolder("module")
        val file = write(module, "src/Card.kt", "one")

        val before = InputFingerprint.of(module, emptyList(), emptyList(), folder.root, emptyList())
        file.writeText("two")
        val after = InputFingerprint.of(module, emptyList(), emptyList(), folder.root, emptyList())

        assertNotEquals(before.getValue("src/Card.kt"), after.getValue("src/Card.kt"))
        assertTrue(before.getValue("src/Card.kt").matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun classpathIsOneKeyThatIgnoresEntryPaths() {
        val jar = write(folder.root, "cache-a/dep.jar", "jar")
        val movedJar = write(folder.root, "cache-b/dep.jar", "jar")
        val dir = write(folder.root, "classes/a/B.class", "bytes").parentFile.parentFile

        val before = InputFingerprint.classpath(listOf(jar, dir))
        val moved = InputFingerprint.classpath(listOf(movedJar, dir))

        assertEquals(setOf("classpath:content"), before.keys)
        assertEquals(before, moved)
    }

    @Test
    fun classpathEntryOrderChangesTheKey() {
        val first = write(folder.root, "a/theme.txt", "red").parentFile
        val second = write(folder.root, "b/theme.txt", "blue").parentFile

        assertNotEquals(
            InputFingerprint.classpath(listOf(first, second)),
            InputFingerprint.classpath(listOf(second, first)),
        )
    }

    @Test
    fun classpathContentChangeChangesTheKey() {
        val jar = write(folder.root, "libs/dep.jar", "one")

        val before = InputFingerprint.classpath(listOf(jar))
        jar.writeText("two")

        assertNotEquals(before, InputFingerprint.classpath(listOf(jar)))
    }

    @Test
    fun extraFilesAreKeyedRelativeToTheirBase() {
        val module = folder.newFolder("root", "app")
        val root = module.parentFile
        val extra = write(root, "buildSrc/Card.kt", "x")
        val included = write(folder.root, "convention/Android.kt", "x")

        val keys = InputFingerprint.of(module, emptyList(), listOf(extra, included), root, emptyList()).keys

        assertEquals(setOf("extra:../convention/Android.kt", "extra:buildSrc/Card.kt"), keys)
    }

    @Test
    fun dependencyProjectFilesAreKeyedByProjectPath() {
        val module = folder.newFolder("app")
        val lib = folder.newFolder("lib")
        write(lib, "src/main/res/values/colors.xml", "red")
        write(lib, "build/intermediates/R.txt", "x")
        write(lib, ".gradle/state.bin", "x")
        write(lib, "inner/src/main/Inner.kt", "x")
        val tree = ProjectTree(":lib", lib, listOf(File(lib, "build"), File(lib, "inner")))

        val keys = InputFingerprint.of(module, emptyList(), emptyList(), folder.root, listOf(tree)).keys

        assertEquals(setOf("project::lib/src/main/res/values/colors.xml"), keys)
    }

    @Test
    fun dependencyResourceEditChangesItsHash() {
        val module = folder.newFolder("app")
        val lib = folder.newFolder("lib")
        val colors = write(lib, "src/main/res/values/colors.xml", "red")
        val tree = listOf(ProjectTree(":lib", lib, emptyList()))

        val before = InputFingerprint.of(module, emptyList(), emptyList(), folder.root, tree)
        colors.writeText("blue")

        assertNotEquals(before, InputFingerprint.of(module, emptyList(), emptyList(), folder.root, tree))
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
