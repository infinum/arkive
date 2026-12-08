package com.infinum.arkive.composeutils

import org.junit.Assert.assertEquals
import org.junit.Test

class ArkiveShotSelectionTest {

    @Test
    fun parsesOneIdPerLine() =
        assertEquals(setOf("com-app-a", "com-app-b"), ArkiveShotSelection.parse("com-app-a\n\ncom-app-b\n"))
}
