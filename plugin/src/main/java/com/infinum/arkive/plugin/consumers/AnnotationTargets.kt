package com.infinum.arkive.plugin.consumers

import org.gradle.api.Project

/**
 * The native (konan) targets `:annotations` publishes klibs for. Keep in sync with the
 * targets in annotations/build.gradle.kts, which are the ones Compose Multiplatform UI
 * publishes: a module with an annotated preview in commonMain can't declare any other.
 */
internal val PUBLISHED_NATIVE_TARGETS = setOf("ios_arm64", "ios_simulator_arm64", "macos_arm64")

/** The published targets as a consumer declares them, for the fallback warning. */
internal const val PUBLISHED_TARGETS_DESCRIPTION =
    "android/jvm, js, wasmJs, iosArm64, iosSimulatorArm64, macosArm64"

/**
 * The consumer's Kotlin targets that `:annotations` is NOT published for, by the names the
 * consumer gave them. A commonMain dependency must resolve for every target, so one such
 * target breaks dependency resolution for the whole module. Read reflectively: the plugin
 * doesn't compile against the Kotlin Gradle plugin. Empty when the targets can't be read,
 * which keeps the commonMain wiring Arkive used before this check existed.
 */
internal fun Project.targetsWithoutAnnotations(): List<String> = runCatching {
    val kotlinExtension = extensions.findByName("kotlin") ?: return emptyList()
    targetsWithoutAnnotations(kotlinExtension.getReflectively("getTargets") as Iterable<*>)
}.getOrDefault(emptyList())

/** [targetsWithoutAnnotations] for already-read KGP `KotlinTarget`s. */
internal fun targetsWithoutAnnotations(targets: Iterable<*>): List<String> = targets
    .filterNotNull()
    .filterNot { it.hasPublishedAnnotations() }
    .map { it.getReflectively("getTargetName").toString() }

/**
 * Whether `:annotations` is published for this KGP `KotlinTarget`. Matched by platform type
 * (KGP's `KotlinPlatformType` constant names) and konan target, never by target name,
 * which the consumer chooses (`iosX64("simulator")`).
 */
private fun Any.hasPublishedAnnotations(): Boolean =
    when (getReflectively("getPlatformType")?.enumName()) {
        "native" -> getReflectively("getKonanTarget")?.getReflectively("getName").toString() in PUBLISHED_NATIVE_TARGETS
        // wasmJs is published, wasmWasi is not; both have the "wasm" platform type.
        "wasm" -> !getReflectively("getWasmTargetType")?.enumName().equals("WASI", ignoreCase = true)
        // common (the metadata target), jvm, androidJvm, js.
        else -> true
    }

private fun Any.getReflectively(getter: String): Any? = javaClass.getMethod(getter).invoke(this)

private fun Any.enumName(): String = (this as? Enum<*>)?.name ?: toString()
