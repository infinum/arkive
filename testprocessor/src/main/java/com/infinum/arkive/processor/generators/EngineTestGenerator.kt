package com.infinum.arkive.processor.generators

import com.infinum.arkive.metadata.SnapshotNames
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.TypeSpec

/**
 * One implementation per snapshot engine; each owns the complete shape of the generated
 * test class — annotations, properties, test methods, failure semantics. The processor
 * only selects an implementation; nothing about an engine leaks outside its generator.
 */
internal interface EngineTestGenerator {

    /** Builds the complete `ArkiveSnapshotTestGenerator` class for this engine. */
    fun generate(): TypeSpec

    companion object {
        const val PACKAGE_NAME = SnapshotNames.PACKAGE_NAME
        const val TEST_CLASS_NAME = SnapshotNames.TEST_CLASS_NAME

        // Everything downstream (SnapshotsGrabber's boundary filter, the showcase
        // generator's filename parsing) keys on this prefix — both engines must use it.
        const val SNAPSHOT_FILE_PREFIX = SnapshotNames.FILE_PREFIX

        const val JUNIT_PACKAGE = "org.junit"

        // Set on the test JVM by :plugin's RetentionArgumentProvider — keep in sync.
        const val RETENTION_SYSTEM_PROPERTY = "arkive.snapshot.retention"

        fun testAnnotation() = ClassName(JUNIT_PACKAGE, "Test")
    }
}
