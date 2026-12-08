package com.infinum.arkive.processor.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceFileClassifierTest {

    private fun classify(vararg files: FileFacts) = SourceFileClassifier.attributableFileNames(files.toList())

    private fun composable(private: Boolean = false) = DeclarationFacts(private, true, false, false)

    private fun file(name: String, declarations: List<DeclarationFacts>, packageName: String = "com.app") =
        FileFacts(name, packageName, declarations)

    @Test
    fun onlyComposablesIsAttributable() =
        assertEquals(
            listOf("Card.kt"),
            classify(file("Card.kt", listOf(composable(), composable(private = true)))),
        )

    @Test
    fun publicValMakesFileUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(file("Colors.kt", listOf(composable(), DeclarationFacts(false, false, false, false)))),
        )

    @Test
    fun privateHelperKeepsFileAttributable() =
        assertEquals(
            listOf("Card.kt"),
            classify(file("Card.kt", listOf(composable(), DeclarationFacts(true, false, false, false)))),
        )

    @Test
    fun inlineOrReadOnlyComposableIsUnattributable() {
        assertEquals(
            emptyList<String>(),
            classify(file("A.kt", listOf(DeclarationFacts(false, true, true, false)))),
        )
        assertEquals(
            emptyList<String>(),
            classify(file("B.kt", listOf(DeclarationFacts(false, true, false, true)))),
        )
    }

    @Test
    fun nameClashWithUnattributableFileIsUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(
                file("Components.kt", listOf(composable())),
                file("Components.kt", listOf(DeclarationFacts(false, false, false, false))),
            ),
        )

    @Test
    fun rootPackageFileIsUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(file("Card.kt", listOf(composable()), packageName = "")),
        )

    @Test
    fun nameClashWithRootPackageFileIsUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(
                file("Card.kt", listOf(composable())),
                file("Card.kt", listOf(composable()), packageName = ""),
            ),
        )

    @Test
    fun javaFilesAreNeverAttributable() =
        assertEquals(emptyList<String>(), classify(file("View.java", emptyList())))

    @Test
    fun resultIsSortedAndDistinct() =
        assertEquals(
            listOf("A.kt", "B.kt"),
            classify(
                file("B.kt", listOf(composable())),
                file("A.kt", listOf(composable())),
                file("B.kt", listOf(composable())),
            ),
        )
}
