package com.infinum.arkive.processor.shared

internal data class DeclarationFacts(
    val isPrivate: Boolean,
    val isComposableFunction: Boolean,
    val isInline: Boolean,
    val isReadOnlyComposable: Boolean,
) {
    val isAttributable: Boolean
        get() = isPrivate || (isComposableFunction && !isInline && !isReadOnlyComposable)
}

internal data class FileFacts(
    val fileName: String,
    val packageName: String,
    val declarations: List<DeclarationFacts>,
)

internal object SourceFileClassifier {
    private const val KOTLIN_EXTENSION = ".kt"

    fun attributableFileNames(files: List<FileFacts>): List<String> =
        files
            .filter { it.fileName.endsWith(KOTLIN_EXTENSION) }
            .groupBy { it.fileName }
            .filterValues { sameNamed -> sameNamed.all(::isAttributable) }
            .keys
            .sorted()

    private fun isAttributable(file: FileFacts): Boolean =
        file.packageName.isNotEmpty() && file.declarations.all { it.isAttributable }
}
