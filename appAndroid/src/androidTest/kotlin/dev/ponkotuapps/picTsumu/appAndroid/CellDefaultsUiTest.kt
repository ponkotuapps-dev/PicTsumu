@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** セル既定値の取消・既定値のみ・既存画像への反映を確認する。 */
internal class CellDefaultsUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "セル既定値の取消・既定値のみ・既存画像への適用" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val directory = File(
                instrumentation.targetContext.cacheDir,
                "defaults-ui-${System.nanoTime()}"
            ).apply { check(mkdir()) }
            val pref = appPref
            val previous = pref.defaultImageSettings()
            val previousEmptyWidth = pref.emptyColumnWidth.value
            val base = ProjectTable.ImageSettings(verticalAlign = 1)
            pref.writeDefaultImageSettingsDurably(base)
            MainActivity.projectDirectoryOverride = directory
            try {
                val source = File(directory, "image.png")
                instrumentation.context.assets.open(
                    "input.png"
                ).use { input -> source.outputStream().use { input.copyTo(it) } }
                val original = ProjectTable(
                    1,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            source.absolutePath,
                            ProjectTable.ImageSettings(horizontalAlign = 7, verticalAlign = 4),
                            ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
                val store = AndroidProjectStore(File(directory, "project.json"))
                store.save(original)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun awaitState(predicate: (MainActivity) -> Boolean) {
                        compose.waitUntil(
                            15_000
                        ) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    fun click(en: String, ja: String, scroll: Boolean = false) {
                        val node = compose.onNode(
                            (hasText(en) or hasText(ja) or hasContentDescription(en) or hasContentDescription(ja)) and
                                hasClickAction()
                        )
                        if (scroll) node.performScrollTo()
                        node.performClick()
                    }
                    fun dialogClick(en: String, ja: String) {
                        compose.onNode(
                            (hasText(en) or hasText(ja)) and hasAnyAncestor(isDialog()) and hasClickAction()
                        ).performClick()
                    }
                    fun edit(value: String, checkBusy: Boolean = false) {
                        click("Edit defaults for new images", "新しい画像の既定値を編集")
                        val field = compose.onNode(
                            hasAnyAncestor(isDialog()) and
                                (hasContentDescription("Vertical alignment") or hasContentDescription("垂直位置"))
                        )
                        field.performScrollTo().performSemanticsAction(
                            SemanticsActions.SetProgress
                        ) { it(value.toFloat()) }
                        val ok = compose.onNode(hasText("OK") and hasAnyAncestor(isDialog()) and hasClickAction())
                        if (checkBusy) {
                            ok.assertIsEnabled()
                            scenario.onActivity { it.viewModel.uiState.updateBusyReason(BusyReason.EDITING_TABLE) }
                            ok.assertIsNotEnabled()
                            scenario.onActivity { it.viewModel.uiState.clearBusyReason(BusyReason.EDITING_TABLE) }
                            ok.assertIsEnabled()
                        }
                        ok.performClick()
                    }
                    awaitState { it.loadedUiState?.let { state -> !state.isBusy && state.table == original } == true }
                    // 色選択を確定しても親の既定値編集を取り消せば永続化しない。
                    click("Edit defaults for new images", "新しい画像の既定値を編集")
                    compose.onNode(hasTestTag("argb-select")).performScrollTo().performClick()
                    val hex = hasTestTag("argb-hex")
                    val colorDialog = isDialog() and hasAnyDescendant(hex)
                    compose.onNode(hex).performScrollTo().performTextReplacement("80402010")
                    compose.onNode(hasText("OK") and hasAnyAncestor(colorDialog)).performClick()
                    compose.onNode(hasTestTag("argb-sample") and hasContentDescription("#80402010")).assertExists()
                    dialogClick("Cancel", "キャンセル")
                    compose.waitUntil(15_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
                    check(pref.defaultImageSettings() == base && store.load() == original)
                    edit("2", checkBusy = true)
                    dialogClick("Cancel", "キャンセル")
                    compose.waitUntil(15_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
                    check(pref.defaultImageSettings() == base && store.load() == original)
                    edit("2")
                    dialogClick("Change defaults only", "既定値だけ変更")
                    compose.waitUntil(
                        15_000
                    ) { pref.defaultImageSettings().verticalAlign == 2 && store.load()?.pendingCellDefaults == null }
                    check(store.load()?.cells == original.cells)
                    edit("3")
                    dialogClick("Apply to existing images", "既存の画像にも適用")
                    compose.waitUntil(15_000) { store.load()?.cells?.singleOrNull()?.settings?.verticalAlign == 3 }
                    val saved = checkNotNull(store.load())
                    check(
                        saved.cells.single().settings.horizontalAlign == 7 &&
                            pref.defaultImageSettings().verticalAlign == 3
                    )
                    scenario.recreate()
                    awaitState { it.loadedUiState?.table == saved }
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                pref.writeDefaultImageSettingsDurably(previous)
                pref.emptyColumnWidth.set(previousEmptyWidth)
                directory.deleteRecursively()
            }
        }
    }
}
