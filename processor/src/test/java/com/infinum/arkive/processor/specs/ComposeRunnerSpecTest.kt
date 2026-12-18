package com.infinum.arkive.processor.specs

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.infinum.arkive.processor.models.ComposeHolder
import java.lang.reflect.Proxy
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeRunnerSpecTest {

    // Whitespace-normalized: KotlinPoet wraps long lines at spaces.
    private val source = ComposeRunnerSpec(
        codeGenerator = unused(),
        holders = emptySet(),
        appPackages = setOf("com.app", "com.app.ui"),
        logger = unused(),
    ).fileSpec().toString().replace(Regex("\\s+"), " ")

    @Test
    fun everyShotGoesThroughUiTreeCapture() {
        assertTrue(source, source.contains("import com.infinum.arkive.composeutils.uitree.ArkiveUiTreeCapture"))
        assertTrue(
            source,
            source.contains("{ name, config, content -> runner(name, config) { ArkiveUiTreeCapture(name, appPackages, content) } }"),
        )
    }

    @Test
    fun theShotConfigReachesTheEngine() {
        assertTrue(source, source.contains("import com.infinum.arkive.composeutils.ArkiveShotConfig"))
        // KotlinPoet writes a multi-parameter lambda type one parameter per line, with a trailing comma.
        assertTrue(
            source,
            source.contains("runComposableTests(runner: ( String, ArkiveShotConfig, @Composable () -> Unit, ) -> Unit)"),
        )
    }

    @Test
    fun theModulePackagesAreBakedIn() {
        assertTrue(source, source.contains("private val appPackages: Set<String> = setOf(\"com.app\", \"com.app.ui\")"))
    }

    @Test
    fun skippedComponentsAreNotShotOutsideVerify() {
        val holder = ComposeHolder(
            name = "Card",
            functionName = "Card",
            packageName = "com.app",
            skip = false,
            group = "",
            tags = emptyList(),
            extraMetadata = emptyList(),
            figmaNodeId = null,
            function = unused<KSFunctionDeclaration>(),
            parameters = emptyList(),
            fileName = "Card.kt",
        )
        val withHolder = ComposeRunnerSpec(
            codeGenerator = unused(),
            holders = setOf(holder),
            appPackages = setOf("com.app"),
            logger = unused(),
        ).fileSpec().toString().replace(Regex("\\s+"), " ")
        assertTrue(withHolder, withHolder.contains("import com.infinum.arkive.composeutils.ArkiveShotSelection"))
        assertTrue(
            withHolder,
            withHolder.contains("if (isVerifyRun || !ArkiveShotSelection.isSkipped(\"com-app-card\")) {"),
        )
    }

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("unexpected call to ${method.name}")
        } as T
}
