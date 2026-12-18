package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.metadata.model.ArkiveModule
import com.infinum.arkive.metadata.model.Component
import com.infinum.arkive.metadata.model.ComponentVariant
import com.infinum.arkive.metadata.model.IncrementalState
import com.infinum.arkive.metadata.model.ShowcaseItem
import com.infinum.arkive.metadata.model.SourceFiles
import com.infinum.arkive.metadata.toJson
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShotSelectionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fingerprint = mapOf("src/main/Card.kt" to "1")

    private fun stateFile(content: String?): File =
        temp.root.resolve("state.json").also { file -> content?.let(file::writeText) }

    @Test
    fun configKeyJoinsEveryInputInOrder() {
        val config = RecordingConfig(
            variant = "uatDebug",
            engine = "roborazzi",
            device = "w411dp",
            testApplication = "com.app.TestApp",
            enableVariants = true,
            enablePreviewParameters = false,
            previewTheme = "com.app.Theme",
            previewThemes = linkedMapOf("forest" to "com.app.Forest", "sunset" to "com.app.Sunset"),
            snapshotRetention = "BASE",
            version = "1.2.3",
        )
        assertEquals(
            "uatDebug|roborazzi|w411dp|com.app.TestApp|true|false|com.app.Theme|" +
                "{forest=com.app.Forest, sunset=com.app.Sunset}|BASE|1.2.3",
            config.key(),
        )
    }

    private val current = IncrementalState("cfg", fingerprint, emptyMap())

    private val pending = current.copy(attributableFiles = mapOf("Card.kt" to "s"))

    private val noGoldens = Goldens("NONE", emptyList())

    private fun decide(
        state: String?,
        forceFullReason: String? = null,
        goldens: Goldens = noGoldens,
    ) = ShotSelection.decide(stateFile(state), current, mapOf("Card.kt" to "s"), forceFullReason, goldens)

    @Test
    fun missingStateIsNoPreviousState() {
        assertEquals(Decision(Selection.All("no previous state"), pending), decide(state = null))
    }

    @Test
    fun corruptStateIsUnreadable() {
        assertEquals(Decision(Selection.All("state unreadable"), pending), decide(state = "{not json"))
    }

    @Test
    fun readableStateIsSelectedFromAndKeptIdsCarryTheirFiles() {
        val state = IncrementalState("cfg", fingerprint, mapOf("a" to listOf("Card.kt"), "b" to listOf("Gone.kt")))
        val changed = IncrementalState("cfg", fingerprint + ("src/main/Gone.kt" to "x"), state.componentFiles)

        assertEquals(
            Decision(Selection.Skip(setOf("a", "b")), pending.copy(componentFiles = state.componentFiles)),
            decide(state = toJson(state)),
        )
        assertEquals(
            Decision(Selection.All("src/main/Gone.kt changed"), pending),
            decide(state = toJson(changed)),
        )
    }

    @Test
    fun pendingCarriesTheTestRunThePreviousShowcaseWasBuiltFrom() {
        val state = IncrementalState("cfg", fingerprint, mapOf("a" to listOf("Card.kt")), testRun = "run-1")

        assertEquals("run-1", decide(state = toJson(state)).pending.testRun)
    }

    @Test
    fun forcedFullRunRecordsEverythingAndCarriesNothing() {
        val state = IncrementalState("cfg", fingerprint, mapOf("a" to listOf("Card.kt")))
        assertEquals(
            Decision(Selection.All("several variants in the same run"), pending),
            decide(state = toJson(state), forceFullReason = "several variants in the same run"),
        )
    }

    @Test
    fun retainedGoldensMissingOnDiskAreReShot() {
        val state = IncrementalState("cfg", fingerprint, mapOf("a" to listOf("Card.kt"), "b" to listOf("Card.kt")))
        val goldens = Goldens("BASE", listOf("com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png"))

        assertEquals(
            Decision(Selection.Skip(setOf("a")), pending.copy(componentFiles = mapOf("a" to listOf("Card.kt")))),
            decide(state = toJson(state), goldens = goldens),
        )
    }

    @Test
    fun withoutRetentionGoldensAreNotRequired() {
        val skip = Selection.Skip(setOf("com.app-card"))
        assertEquals(skip, ShotSelection.keepRecordedGoldens(skip, Goldens("NONE", emptyList())))
    }

    @Test
    fun aBaseGoldenMatchesItsIdCaseInsensitively() {
        val skip = Selection.Skip(setOf("com.app-card", "com.app-row"))
        val goldens = Goldens(
            "ALL",
            listOf("com.infinum.arkive_arkivesnapshottestgenerator_testallcomposablefunctions_com.app-card.png"),
        )
        assertEquals(Selection.Skip(setOf("com.app-card")), ShotSelection.keepRecordedGoldens(skip, goldens))
    }

    @Test
    fun variantGoldensAndForeignFilesDoNotCountAsABaseGolden() {
        val skip = Selection.Skip(setOf("com.app-card"))
        val goldens = Goldens(
            "BASE",
            listOf(
                "com.infinum.arkive_ArkiveSnapshotTestGenerator_com.app-card_density_ldpi.png",
                "MyOwnTest_com.app-card.png",
            ),
        )
        assertEquals(Selection.Skip(emptySet()), ShotSelection.keepRecordedGoldens(skip, goldens))
    }

    @Test
    fun anIdEndingInAnotherIdDoesNotLendItsGolden() {
        val skip = Selection.Skip(setOf("com.app-card", "com.lib_com.app-card"))
        val goldens = Goldens("BASE", listOf("com.infinum.arkive_ArkiveSnapshotTestGenerator_com.lib_com.app-card.png"))

        assertEquals(Selection.Skip(setOf("com.lib_com.app-card")), ShotSelection.keepRecordedGoldens(skip, goldens))
    }

    @Test
    fun aPaparazziGoldenOfAnIdEndingInAnotherIdDoesNotLendItsGolden() {
        val skip = Selection.Skip(setOf("com.app-card"))
        val goldens = Goldens(
            "BASE",
            listOf("com.infinum.arkive_arkivesnapshottestgenerator_testallcomposablefunctions_com.lib_com.app-card.png"),
        )

        assertEquals(Selection.Skip(emptySet()), ShotSelection.keepRecordedGoldens(skip, goldens))
    }

    @Test
    fun aComponentWhoseGoldenChangedIsReShot() {
        val skip = Selection.Skip(setOf("a", "b"))
        val goldens = Goldens(
            "BASE",
            listOf("com.infinum.arkive_ArkiveSnapshotTestGenerator_a.png", "com.infinum.arkive_ArkiveSnapshotTestGenerator_b.png"),
            changedIds = setOf("a"),
        )
        assertEquals(Selection.Skip(setOf("b")), ShotSelection.keepRecordedGoldens(skip, goldens))
    }

    private val goldenDir by lazy { temp.newFolder("goldens") }

    private val showcaseDir by lazy { temp.newFolder("showcase") }

    private fun shown(id: String, variants: List<String> = emptyList()) =
        ShowcaseItem(
            Component(id, id, id, "com.app", "File.kt", "", emptyList(), emptyList()),
            "images/com.infinum.arkive_ArkiveSnapshotTestGenerator_$id.png",
            variants.map { ComponentVariant("density", it, "images/com.infinum.arkive_ArkiveSnapshotTestGenerator_${id}_density_$it.png") },
        )

    private fun image(item: ShowcaseItem, path: String = item.snapshotPath, content: String = "png"): File =
        showcaseDir.resolve(path).apply {
            parentFile.mkdirs()
            writeText(content)
        }

    private fun golden(name: String, content: String = "png"): File =
        goldenDir.resolve(name).apply { writeText(content) }

    @Test
    fun goldensIdenticalToTheShowcaseChangeNothing() {
        val a = shown("a").also { image(it) }
        val goldens = listOf(golden(File(a.snapshotPath).name))
        assertEquals(emptySet<String>(), ShotSelection.idsWithChangedGoldens(goldens, showcaseDir, listOf(a)))
    }

    @Test
    fun aGoldenThatDiffersFromTheShowcaseMarksItsComponent() {
        val a = shown("a").also { image(it) }
        val b = shown("b").also { image(it) }
        val goldens = listOf(golden(File(a.snapshotPath).name, "edited"), golden(File(b.snapshotPath).name))
        assertEquals(setOf("a"), ShotSelection.idsWithChangedGoldens(goldens, showcaseDir, listOf(a, b)))
    }

    @Test
    fun aVariantGoldenThatDiffersMarksItsComponent() {
        val a = shown("a", variants = listOf("xxhdpi"))
        image(a)
        image(a, a.variants.single().snapshotPath)
        val goldens = listOf(
            golden(File(a.snapshotPath).name),
            golden(File(a.variants.single().snapshotPath).name, "edited"),
        )
        assertEquals(setOf("a"), ShotSelection.idsWithChangedGoldens(goldens, showcaseDir, listOf(a)))
    }

    @Test
    fun aGoldenWithoutItsShowcaseImageMarksItsComponent() {
        val a = shown("a")
        assertEquals(
            setOf("a"),
            ShotSelection.idsWithChangedGoldens(listOf(golden(File(a.snapshotPath).name)), showcaseDir, listOf(a)),
        )
    }

    @Test
    fun goldensAreMatchedToShowcaseImagesInAnyCase() {
        val a = shown("a").also { image(it) }
        val goldens = listOf(golden(File(a.snapshotPath).name.lowercase(), "edited"))
        assertEquals(setOf("a"), ShotSelection.idsWithChangedGoldens(goldens, showcaseDir, listOf(a)))
    }

    @Test
    fun missingGoldensAndGoldensOfNoShownComponentAreNotChanges() {
        val a = shown("a", variants = listOf("xxhdpi")).also { image(it) }
        val goldens = listOf(golden(File(a.snapshotPath).name), golden("com.infinum.arkive_ArkiveSnapshotTestGenerator_z.png"))
        assertEquals(emptySet<String>(), ShotSelection.idsWithChangedGoldens(goldens, showcaseDir, listOf(a)))
    }

    @Test
    fun showcaseItemsAreRead() {
        val file = temp.root.resolve("arkive-showcase.json")
        file.writeText(toJson(ArkiveModule("sample", listOf(shown("a")))))
        assertEquals(listOf("a"), ShotSelection.showcaseItems(file).map { it.component.id })
    }

    @Test
    fun aMissingOrCorruptShowcaseHasNoItems() {
        val file = temp.root.resolve("arkive-showcase.json")
        assertEquals(emptyList<ShowcaseItem>(), ShotSelection.showcaseItems(file))
        file.writeText("{")
        assertEquals(emptyList<ShowcaseItem>(), ShotSelection.showcaseItems(file))
    }

    @Test
    fun recordingEverythingIgnoresGoldens() {
        val all = Selection.All("no previous state")
        assertEquals(all, ShotSelection.keepRecordedGoldens(all, Goldens("BASE", emptyList())))
    }

    @Test
    fun fullRunReasons() {
        assertEquals(ShotSelection.NEEDS_UI_TREE, ShotSelection.fullRunReason(false, true, 2))
        assertEquals(ShotSelection.FULL_RUN, ShotSelection.fullRunReason(true, true, 2))
        assertEquals("several variants in the same run", ShotSelection.fullRunReason(true, false, 2))
        assertNull(ShotSelection.fullRunReason(true, false, 1))
    }

    @Test
    fun sourcesFingerprintIsRead() {
        val file = temp.newFile("sources.json").apply { writeText(toJson(fingerprint)) }
        assertEquals(fingerprint, ShotSelection.readSources(file))
    }

    @Test
    fun missingOrCorruptSourcesFingerprintFails() {
        val corrupt = temp.newFile("corrupt.json").apply { writeText("[") }
        assertThrows(IOException::class.java) { ShotSelection.readSources(temp.root.resolve("missing.json")) }
        assertThrows(IOException::class.java) { ShotSelection.readSources(corrupt) }
    }

    @Test
    fun sourceFilesAreRead() {
        val file = temp.newFile("source_files.json").apply {
            writeText(toJson(SourceFiles(mapOf("Card.kt" to "s1", "Screen.kt" to "s2"))))
        }
        assertEquals(mapOf("Card.kt" to "s1", "Screen.kt" to "s2"), ShotSelection.attributableFiles(file))
    }

    @Test
    fun missingOrCorruptSourceFilesAttributeNothing() {
        val corrupt = temp.newFile("corrupt.json").apply { writeText("[") }
        assertEquals(emptyMap<String, String>(), ShotSelection.attributableFiles(temp.root.resolve("missing.json")))
        assertEquals(emptyMap<String, String>(), ShotSelection.attributableFiles(corrupt))
    }

    @Test
    fun skipListIsSortedOneIdPerLine() {
        assertEquals("a\nb\n", ShotSelection.skipList(Selection.Skip(setOf("b", "a"))))
    }

    @Test
    fun recordingEverythingSkipsNothing() {
        assertEquals("", ShotSelection.skipList(Selection.All("no previous state")))
        assertEquals("", ShotSelection.skipList(Selection.Skip(emptySet())))
    }

    @Test
    fun messageCountsKeptComponents() {
        assertEquals(
            "Arkive: incremental recording — 2 component(s) kept, re-recording the rest",
            ShotSelection.message(Selection.Skip(setOf("a", "b"))),
        )
    }

    @Test
    fun messageNamesTheReasonForRecordingEverything() {
        assertEquals(
            "Arkive: incremental recording — re-recording everything (configuration changed)",
            ShotSelection.message(Selection.All("configuration changed")),
        )
    }

    @Test
    fun fingerprintFailureRecordsEverything() {
        assertEquals(
            Selection.All("fingerprint failed: gone.kt"),
            ShotSelection.fingerprintFailed(IOException("gone.kt")),
        )
    }
}
