package com.infinum.arkive.processor.specs

import com.google.devtools.ksp.getVisibility
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Visibility
import com.infinum.arkive.metadata.model.SourceFiles
import com.infinum.arkive.metadata.toJson
import com.infinum.arkive.processor.shared.DeclarationFacts
import com.infinum.arkive.processor.shared.FileFacts
import com.infinum.arkive.processor.shared.SourceFileClassifier
import java.io.File

internal class SourceFilesSpec(
    private val codeGenerator: CodeGenerator,
    private val files: Sequence<KSFile>,
) : Spec {
    override fun write() {
        val attributable = SourceFileClassifier.attributableFileNames(files.map { it.toFacts() }.toList())
        codeGenerator.createNewFileByPath(
            dependencies = Dependencies.ALL_FILES,
            path = SOURCE_FILES_RESOURCES_PATH,
            extensionName = SOURCE_FILES_EXTENSION,
        ).bufferedWriter().use {
            it.write(toJson(SourceFiles(attributable)))
        }
    }

    private fun KSFile.toFacts() = FileFacts(
        fileName = fileName,
        packageName = packageName.asString(),
        declarations = declarations.map { it.toFacts() }.toList(),
    )

    private fun KSDeclaration.toFacts(): DeclarationFacts {
        val function = this as? KSFunctionDeclaration
        return DeclarationFacts(
            isPrivate = getVisibility() == Visibility.PRIVATE,
            isComposableFunction = function != null && function.hasAnnotation(COMPOSABLE),
            isInline = function != null && Modifier.INLINE in function.modifiers,
            isReadOnlyComposable = function != null && function.hasAnnotation(READ_ONLY_COMPOSABLE),
        )
    }

    private fun KSFunctionDeclaration.hasAnnotation(qualifiedName: String): Boolean =
        annotations.any { it.matches(qualifiedName) }

    private fun KSAnnotation.matches(qualifiedName: String): Boolean =
        shortName.asString() == qualifiedName.substringAfterLast('.') &&
            annotationType.resolve().declaration.qualifiedName?.asString() == qualifiedName

    companion object {
        private val SOURCE_FILES_RESOURCES_PATH = "arkive${File.separator}source_files"
        private const val SOURCE_FILES_EXTENSION = "json"
        private const val COMPOSABLE = "androidx.compose.runtime.Composable"
        private const val READ_ONLY_COMPOSABLE = "androidx.compose.runtime.ReadOnlyComposable"
    }
}
