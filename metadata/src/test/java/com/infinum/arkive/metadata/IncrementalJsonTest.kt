package com.infinum.arkive.metadata

import com.infinum.arkive.metadata.model.IncrementalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncrementalJsonTest {

    @Test
    fun stateRoundTrips() {
        val state = IncrementalState("cfg", mapOf("src/main/A.kt" to "ab"), mapOf("com-app-card" to listOf("Card.kt")))
        assertEquals(state, fromJson<IncrementalState>(toJson(state)))
    }

    @Test
    fun treeFilesAreRead() =
        assertEquals(listOf("Card.kt", "Theme.kt"), uiTreeFiles("""{"schemaVersion":1,"id":"x","files":["Card.kt","Theme.kt"],"root":{}}"""))

    @Test
    fun treeWithoutFilesIsNull() = assertNull(uiTreeFiles("""{"schemaVersion":1,"id":"x"}"""))
}
