package com.infinum.arkive.processor.collectors

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSName
import com.google.devtools.ksp.symbol.KSValueArgument
import com.infinum.arkive.processor.models.ComposeHolder
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewCollectorTest {

    @Test
    fun anUnnamedPreviewIsTitledAfterItsFunction() {
        // KSP reports an argument the source leaves out with its default value, "" for @Preview's name.
        val holder = collect(functionName = "GreetingPreview", previewName = "")

        assertEquals("GreetingPreview", holder.name)
    }

    @Test
    fun aNamedPreviewKeepsItsName() {
        val holder = collect(functionName = "GreetingPreview", previewName = "Greeting")

        assertEquals("Greeting", holder.name)
    }

    @Test
    fun theIdComesFromTheFunctionWhateverTheName() {
        val ids = listOf("", "Greeting").map { collect(functionName = "GreetingPreview", previewName = it).functionId }

        assertEquals(listOf("com-app-ui-greetingpreview", "com-app-ui-greetingpreview"), ids)
    }

    private fun collect(functionName: String, previewName: String): ComposeHolder {
        val nameArgument = fake<KSValueArgument>("getName" to FakeName("name"), "getValue" to previewName)
        val preview = fake<KSAnnotation>("getShortName" to FakeName("Preview"), "getArguments" to listOf(nameArgument))
        val function = fake<KSFunctionDeclaration>(
            "getSimpleName" to FakeName(functionName),
            "getPackageName" to FakeName("com.app.ui"),
            "getAnnotations" to sequenceOf(preview),
            "getParameters" to emptyList<Any>(),
            "getContainingFile" to null,
        )
        return PreviewCollector(
            resolver = fake<Resolver>("getSymbolsWithAnnotation" to sequenceOf(function)),
            logger = fake<KSPLogger>("info" to null),
        ).collect().single()
    }

    private class FakeName(private val name: String) : KSName {
        override fun asString(): String = name
        override fun getQualifier(): String = name.substringBeforeLast('.', "")
        override fun getShortName(): String = name.substringAfterLast('.')
    }

    // Answers only the listed members, by JVM method name; any other call fails the test.
    private inline fun <reified T : Any> fake(vararg members: Pair<String, Any?>): T {
        val answers = members.toMap()
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            check(method.name in answers) { "unexpected call to ${method.name}" }
            answers[method.name]
        } as T
    }
}
