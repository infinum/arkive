package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.IncrementalState
import org.junit.Assert.assertEquals
import org.junit.Test

class ShotSelectorTest {

    private val attributable = mapOf("Card.kt" to "s1", "Screen.kt" to "s2", "Other.kt" to "s3")

    private val fingerprint = mapOf(
        "src/main/Card.kt" to "1",
        "src/main/Screen.kt" to "2",
        "src/main/Other.kt" to "3",
        "src/main/res/values/strings.xml" to "4",
        "classpath:content" to "5",
    )

    private val previous = IncrementalState(
        config = "cfg",
        fingerprint = fingerprint,
        componentFiles = mapOf(
            "a" to listOf("Card.kt"),
            "b" to listOf("Screen.kt", "Card.kt"),
            "c" to listOf("Other.kt"),
        ),
        attributableFiles = attributable,
    )

    private fun select(
        current: Map<String, String>,
        state: IncrementalState? = previous,
        config: String = "cfg",
        attributableFiles: Map<String, String> = attributable,
    ) = ShotSelector.select(state, config, current, attributableFiles)

    @Test
    fun noPreviousStateSelectsAll() {
        assertEquals(Selection.All("no previous state"), select(fingerprint, state = null))
    }

    @Test
    fun configChangeSelectsAll() {
        assertEquals(Selection.All("configuration changed"), select(fingerprint, config = "other"))
    }

    @Test
    fun unattributableChangeSelectsAll() {
        val current = fingerprint + ("src/main/res/values/strings.xml" to "changed")
        assertEquals(Selection.All("src/main/res/values/strings.xml changed"), select(current))
    }

    @Test
    fun removedFileCountsAsChanged() {
        val state = previous.copy(fingerprint = fingerprint + ("src/main/Gone.kt" to "9"))
        assertEquals(Selection.All("src/main/Gone.kt changed"), select(fingerprint, state = state))
    }

    @Test
    fun attributableChangeSkipsUntouched() {
        val current = fingerprint + ("src/main/Card.kt" to "changed")
        assertEquals(Selection.Skip(setOf("c")), select(current))
    }

    @Test
    fun noChangeSkipsEverythingKnown() {
        assertEquals(Selection.Skip(setOf("a", "b", "c")), select(fingerprint))
    }

    @Test
    fun classpathChangeSelectsAll() {
        val current = fingerprint + ("classpath:content" to "changed")
        assertEquals(Selection.All("classpath:content changed"), select(current))
    }

    @Test
    fun extraKeyIsNeverAttributableEvenWithKtExtension() {
        val state = previous.copy(fingerprint = fingerprint + ("extra:buildSrc/src/main/kotlin/Card.kt" to "1"))
        val current = fingerprint + ("extra:buildSrc/src/main/kotlin/Card.kt" to "changed")
        assertEquals(Selection.All("extra:buildSrc/src/main/kotlin/Card.kt changed"), select(current, state = state))
    }

    @Test
    fun projectKeyIsNeverAttributableEvenWithKtExtension() {
        val state = previous.copy(fingerprint = fingerprint + ("project::lib/src/main/Card.kt" to "1"))
        val current = fingerprint + ("project::lib/src/main/Card.kt" to "changed")
        assertEquals(Selection.All("project::lib/src/main/Card.kt changed"), select(current, state = state))
    }

    @Test
    fun reasonNamesFirstSortedUnattributableKey() {
        val current = fingerprint +
            ("src/main/res/values/strings.xml" to "changed") +
            ("classpath:content" to "changed") +
            ("src/main/Card.kt" to "changed")
        assertEquals(Selection.All("classpath:content changed"), select(current))
    }

    @Test
    fun fileThatBecameAttributableSelectsAll() {
        val state = previous.copy(attributableFiles = attributable - "Other.kt")
        val current = fingerprint + ("src/main/Other.kt" to "changed")
        assertEquals(Selection.All("src/main/Other.kt changed"), select(current, state = state))
    }

    @Test
    fun newAttributableFileSelectsAll() {
        val current = fingerprint + ("src/main/New.kt" to "9")
        assertEquals(Selection.All("src/main/New.kt changed"), select(current, attributableFiles = attributable + ("New.kt" to "s9")))
    }

    @Test
    fun changedSignaturesSelectAll() {
        val current = fingerprint + ("src/main/Other.kt" to "changed")
        assertEquals(
            Selection.All("src/main/Other.kt changed"),
            select(current, attributableFiles = attributable + ("Other.kt" to "overload added")),
        )
    }
}
