package com.infinum.arkive.processor.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceFileClassifierTest {

    private fun classify(vararg files: FileFacts) = SourceFileClassifier.attributableFileNames(files.toList())

    private fun composable(private: Boolean = false) = DeclarationFacts(private, true, false, false)

    @Test
    fun onlyComposablesIsAttributable() =
        assertEquals(
            listOf("Card.kt"),
            classify(FileFacts("Card.kt", listOf(composable(), composable(private = true)))),
        )

    @Test
    fun publicValMakesFileUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(FileFacts("Colors.kt", listOf(composable(), DeclarationFacts(false, false, false, false)))),
        )

    @Test
    fun privateHelperKeepsFileAttributable() =
        assertEquals(
            listOf("Card.kt"),
            classify(FileFacts("Card.kt", listOf(composable(), DeclarationFacts(true, false, false, false)))),
        )

    @Test
    fun inlineOrReadOnlyComposableIsUnattributable() {
        assertEquals(
            emptyList<String>(),
            classify(FileFacts("A.kt", listOf(DeclarationFacts(false, true, true, false)))),
        )
        assertEquals(
            emptyList<String>(),
            classify(FileFacts("B.kt", listOf(DeclarationFacts(false, true, false, true)))),
        )
    }

    @Test
    fun nameClashWithUnattributableFileIsUnattributable() =
        assertEquals(
            emptyList<String>(),
            classify(
                FileFacts("Components.kt", listOf(composable())),
                FileFacts("Components.kt", listOf(DeclarationFacts(false, false, false, false))),
            ),
        )

    @Test
    fun javaFilesAreNeverAttributable() =
        assertEquals(emptyList<String>(), classify(FileFacts("View.java", emptyList())))

    @Test
    fun resultIsSortedAndDistinct() =
        assertEquals(
            listOf("A.kt", "B.kt"),
            classify(
                FileFacts("B.kt", listOf(composable())),
                FileFacts("A.kt", listOf(composable())),
                FileFacts("B.kt", listOf(composable())),
            ),
        )
}
