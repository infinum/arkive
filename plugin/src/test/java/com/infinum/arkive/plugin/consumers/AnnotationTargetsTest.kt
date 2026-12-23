package com.infinum.arkive.plugin.consumers

import org.junit.Assert.assertEquals
import org.junit.Test

class AnnotationTargetsTest {

    @Test
    fun targetsComposeUiSupportsNeedNoFallback() {
        val targets = listOf(
            FakeTarget("metadata", "common"),
            FakeTarget("android", "androidJvm"),
            FakeTarget("desktop", "jvm"),
            FakeTarget("js", "js"),
            FakeTarget("wasmJs", "wasm", wasmTargetType = FakeWasmTargetType.JS),
            FakeTarget("iosArm64", "native", FakeKonanTarget("ios_arm64")),
            FakeTarget("iosSimulatorArm64", "native", FakeKonanTarget("ios_simulator_arm64")),
            FakeTarget("macosArm64", "native", FakeKonanTarget("macos_arm64")),
        )

        assertEquals(emptyList<String>(), targetsWithoutAnnotations(targets))
    }

    @Test
    fun unpublishedTargetsAreReportedByTheirDeclaredNames() {
        val targets = listOf(
            FakeTarget("android", "androidJvm"),
            FakeTarget("iosArm64", "native", FakeKonanTarget("ios_arm64")),
            FakeTarget("simulator", "native", FakeKonanTarget("ios_x64")),
            FakeTarget("tvosArm64", "native", FakeKonanTarget("tvos_arm64")),
            FakeTarget("linuxX64", "native", FakeKonanTarget("linux_x64")),
            FakeTarget("wasmWasi", "wasm", wasmTargetType = FakeWasmTargetType.WASI),
        )

        assertEquals(
            listOf("simulator", "tvosArm64", "linuxX64", "wasmWasi"),
            targetsWithoutAnnotations(targets),
        )
    }

    @Test
    fun aRenamedSupportedTargetIsMatchedByItsKonanTarget() {
        val targets = listOf(FakeTarget("ios", "native", FakeKonanTarget("ios_arm64")))

        assertEquals(emptyList<String>(), targetsWithoutAnnotations(targets))
    }
}

/** Stands in for KGP's KotlinTarget: the code under test reads these getters reflectively. */
class FakeTarget(
    private val targetName: String,
    private val platformType: String,
    private val konanTarget: FakeKonanTarget? = null,
    private val wasmTargetType: FakeWasmTargetType? = null,
) {
    fun getTargetName(): String = targetName

    fun getPlatformType(): String = platformType

    fun getKonanTarget(): FakeKonanTarget? = konanTarget

    fun getWasmTargetType(): FakeWasmTargetType? = wasmTargetType
}

/** Stands in for KonanTarget, whose getName() is the konan name (ios_x64). */
class FakeKonanTarget(private val konanName: String) {
    fun getName(): String = konanName
}

/** Stands in for KotlinWasmTargetType. */
enum class FakeWasmTargetType { JS, WASI }
