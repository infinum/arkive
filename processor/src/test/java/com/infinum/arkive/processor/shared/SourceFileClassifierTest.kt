package com.infinum.arkive.processor.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SourceFileClassifierTest {

    private fun classify(vararg files: FileFacts) = SourceFileClassifier.attributableFiles(files.toList()).keys.toList()

    private fun hash(vararg files: FileFacts) = SourceFileClassifier.attributableFiles(files.toList()).getValue("Card.kt")

    private fun composable(signature: String = "Card()", private: Boolean = false) =
        DeclarationFacts(private, true, false, false, signature)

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

    @Test
    fun sameSignaturesGiveTheSameHash() =
        assertEquals(
            hash(file("Card.kt", listOf(composable("Card(text:kotlin.String)")))),
            hash(file("Card.kt", listOf(composable("Card(text:kotlin.String)")))),
        )

    @Test
    fun addedOverloadChangesTheHash() =
        assertNotEquals(
            hash(file("Card.kt", listOf(composable("Card(value:kotlin.Number)")))),
            hash(file("Card.kt", listOf(composable("Card(value:kotlin.Number)"), composable("Card(value:kotlin.Int)")))),
        )

    @Test
    fun changedParameterChangesTheHash() =
        assertNotEquals(
            hash(file("Card.kt", listOf(composable("Card(text:kotlin.String)")))),
            hash(file("Card.kt", listOf(composable("Card(text:kotlin.String=)")))),
        )

    @Test
    fun privateFunctionsDoNotChangeTheHash() =
        assertEquals(
            hash(file("Card.kt", listOf(composable()))),
            hash(file("Card.kt", listOf(composable(), composable(private = true, signature = "Helper()")))),
        )

    @Test
    fun packageIsPartOfTheHash() =
        assertNotEquals(
            hash(file("Card.kt", listOf(composable()))),
            hash(file("Card.kt", listOf(composable()), packageName = "com.other")),
        )

    @Test
    fun sameNamedFilesShareOneHashRegardlessOfOrder() =
        assertEquals(
            hash(file("Card.kt", listOf(composable("A()"))), file("Card.kt", listOf(composable("B()")), "com.b")),
            hash(file("Card.kt", listOf(composable("B()")), "com.b"), file("Card.kt", listOf(composable("A()")))),
        )
}
