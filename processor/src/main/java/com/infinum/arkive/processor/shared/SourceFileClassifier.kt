package com.infinum.arkive.processor.shared

import java.security.MessageDigest

internal data class DeclarationFacts(
    val isPrivate: Boolean,
    val isComposableFunction: Boolean,
    val isInline: Boolean,
    val isReadOnlyComposable: Boolean,
    val signature: String = "",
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

    fun attributableFiles(files: List<FileFacts>): Map<String, String> =
        files
            .filter { it.fileName.endsWith(KOTLIN_EXTENSION) }
            .groupBy { it.fileName }
            .filterValues { sameNamed -> sameNamed.all(::isAttributable) }
            .mapValues { (_, sameNamed) -> signatureHash(sameNamed) }
            .toSortedMap()

    private fun isAttributable(file: FileFacts): Boolean =
        file.packageName.isNotEmpty() && file.declarations.all { it.isAttributable }

    private fun signatureHash(sameNamed: List<FileFacts>): String {
        val signatures = sameNamed
            .flatMap { file -> file.declarations.filterNot { it.isPrivate }.map { "${file.packageName}:${it.signature}" } }
            .sorted()
            .joinToString("\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(signatures.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
