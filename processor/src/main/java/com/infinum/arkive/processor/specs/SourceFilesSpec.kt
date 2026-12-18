package com.infinum.arkive.processor.specs

import com.google.devtools.ksp.getVisibility
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSTypeArgument
import com.google.devtools.ksp.symbol.KSTypeParameter
import com.google.devtools.ksp.symbol.KSTypeReference
import com.google.devtools.ksp.symbol.KSValueParameter
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Variance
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
        val attributable = SourceFileClassifier.attributableFiles(files.map { it.toFacts() }.toList())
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
        val isPrivate = getVisibility() == Visibility.PRIVATE
        val isComposable = function != null && function.hasAnnotation(COMPOSABLE)
        return DeclarationFacts(
            isPrivate = isPrivate,
            isComposableFunction = isComposable,
            isInline = function != null && Modifier.INLINE in function.modifiers,
            isReadOnlyComposable = function != null && function.hasAnnotation(READ_ONLY_COMPOSABLE),
            signature = function?.takeIf { isComposable && !isPrivate }?.signature().orEmpty(),
        )
    }

    private fun KSFunctionDeclaration.signature(): String = buildString {
        if (typeParameters.isNotEmpty()) {
            append(typeParameters.joinToString(",", "<", ">") { it.render() })
        }
        extensionReceiver?.let { append(it.render()).append('.') }
        append(simpleName.asString())
        append(parameters.joinToString(",", "(", ")") { it.render() })
        returnType?.let { append(':').append(it.render()) }
        annotations.firstOrNull { it.matches(DEPRECATED) }?.let { deprecated ->
            append(deprecated.arguments.joinToString(",", "@Deprecated(", ")") { "${it.name?.asString()}=${it.value}" })
        }
    }

    private fun KSTypeParameter.render(): String =
        listOfNotNull(
            "reified".takeIf { isReified },
            variance.label.takeIf(String::isNotEmpty),
            name.asString() + bounds.joinToString("&", ":") { it.render() },
        ).joinToString(" ")

    private fun KSValueParameter.render(): String =
        "${if (isVararg) "vararg " else ""}${name?.asString()}:${type.render()}${if (hasDefault) "=" else ""}"

    private fun KSTypeReference.render(): String {
        val annotationText = annotations.joinToString("") { "@${it.shortName.asString()} " }
        val type = resolve()
        if (type.isError) {
            return "$annotationText?$this"
        }
        val name = type.declaration.qualifiedName?.asString() ?: type.declaration.simpleName.asString()
        val arguments = if (type.arguments.isEmpty()) "" else type.arguments.joinToString(",", "<", ">") { it.render() }
        return "$annotationText$name$arguments${if (type.isMarkedNullable) "?" else ""}"
    }

    private fun KSTypeArgument.render(): String =
        if (variance == Variance.STAR) {
            "*"
        } else {
            listOfNotNull(variance.label.takeIf(String::isNotEmpty), type?.render()).joinToString(" ")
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
        private const val DEPRECATED = "kotlin.Deprecated"
    }
}
