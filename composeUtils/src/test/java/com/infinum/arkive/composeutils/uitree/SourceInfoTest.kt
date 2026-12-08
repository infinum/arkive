package com.infinum.arkive.composeutils.uitree

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceInfoTest {

    private val sampleHash = AppPackages.packageHash("com.infinum.arkive.sample.components")
    private val layoutHash = AppPackages.packageHash("androidx.compose.foundation.layout")

    @Test
    fun functionGroupNamesItsDefinitionFile() =
        assertEquals(
            SourceDefinition("Avatars.kt", sampleHash),
            SourceInfo.definition("C(Avatar)N(initials,modifier,size:c#ui.unit.Dp)35@1264L375:Avatars.kt#ltqayh"),
        )

    @Test
    fun functionWithoutCallsNamesItsDefinitionFile() =
        assertEquals(
            SourceDefinition("Avatars.kt", sampleHash),
            SourceInfo.definition("C(PreviewAvatar)89@3320L49:Avatars.kt#ltqayh"),
        )

    @Test
    fun lambdaGroupNamesItsDefinitionFile() {
        assertEquals(SourceDefinition("Avatars.kt", sampleHash), SourceInfo.definition("C:Avatars.kt#ltqayh"))
        assertEquals(
            SourceDefinition("Avatars.kt", sampleHash),
            SourceInfo.definition("C75@2851L11,72@2711L444:Avatars.kt#ltqayh"),
        )
    }

    @Test
    fun inlineLibraryCallNamesTheLibraryFile() =
        assertEquals(
            SourceDefinition("Box.kt", layoutHash),
            SourceInfo.definition("CC(Box)N(modifier,contentAlignment,propagateMinConstraints,content)71@3424L131:Box.kt#2w3rfo"),
        )

    @Test
    fun groupWithoutFileHasNoDefinition() {
        assertNull(SourceInfo.definition("C101@5233L9"))
        assertNull(SourceInfo.definition("C(Avatar)N(initials,modifier,size:c#ui.unit.Dp)35@1264L375"))
        assertNull(SourceInfo.definition(""))
    }
}
