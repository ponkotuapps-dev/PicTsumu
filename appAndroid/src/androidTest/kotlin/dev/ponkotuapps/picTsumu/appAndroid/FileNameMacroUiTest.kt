@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.util.koin
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 出力名のマクロ挿入と Android 保存先の入力を確認する。 */
internal class FileNameMacroUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "選択したファイル名の文字列を日時マクロで置換し保存する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val project = File(context.cacheDir, "name-macro-${System.nanoTime()}").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = project
            val folderPref = koin.get<AppPref>().androidOutputFolder
            val previousFolder = folderPref.value
            try {
                val store = AndroidProjectStore(File(project, "project.json"))
                store.save(
                    ProjectTable(
                        1,
                        1,
                        1,
                        emptyList(),
                        emptyList(),
                        ProjectTable.OutputSettings(nameTemplate = "ABCDEF")
                    )
                )
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var opened = false
                        scenario.onActivity {
                            it.loadedUiState?.let { state ->
                                state.select(Screen.Save)
                                opened = true
                            }
                        }
                        opened
                    }
                    compose.onNode(
                        hasText("ABCDEF", substring = true) and hasClickAction()
                    ).performScrollTo().performClick()
                    val field = hasSetTextAction() and hasAnyAncestor(isDialog())
                    val ok = hasText("OK") and hasAnyAncestor(isDialog())
                    compose.onNode(field).performTextReplacement("")
                    compose.onNode(ok).assertIsNotEnabled()
                    compose.onNode(field).performTextReplacement("\${unknown}")
                    compose.onNode(ok).assertIsNotEnabled()
                    compose.onNode(field).performTextReplacement("ABCDEF")
                    compose.onNode(ok).assertIsEnabled()
                    scenario.onActivity { it.viewModel.uiState.updateBusyReason(BusyReason.EDITING_TABLE) }
                    compose.onNode(ok).assertIsNotEnabled()
                    scenario.onActivity { it.viewModel.uiState.clearBusyReason(BusyReason.EDITING_TABLE) }
                    compose.onNode(ok).assertIsEnabled()
                    compose.onNode(field).performTextInputSelection(TextRange(2, 4))
                    scenario.recreate()
                    compose.onNode(
                        field
                    ).assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(2, 4)))
                    compose.onNode(
                        hasContentDescription("Insert a macro") or hasContentDescription("マクロを挿入")
                    ).performClick()
                    compose.onNode(hasText("\${year}")).performScrollTo().performClick()
                    compose.onNode(
                        field
                    ).assert(
                        SemanticsMatcher.expectValue(
                            SemanticsProperties.EditableText,
                            androidx.compose.ui.text.AnnotatedString("AB\${year}EF")
                        )
                    )
                    compose.onNode(field).performTextReplacement("AB\${year}EF.")
                    compose.onNode(field).performTextInputSelection(TextRange("AB\${year}EF.".length))
                    compose.onNode(
                        hasContentDescription("Insert a macro") or hasContentDescription("マクロを挿入")
                    ).performClick()
                    compose.onNode(hasText("\${ext}")).performScrollTo().performClick()
                    val lower = "AB\${year}EF.\${ext}"
                    compose.onNode(
                        field
                    ).assert(
                        SemanticsMatcher.expectValue(
                            SemanticsProperties.EditableText,
                            androidx.compose.ui.text.AnnotatedString(lower)
                        )
                    )
                    compose.onNode(field).performTextInputSelection(TextRange(lower.length - 6, lower.length))
                    compose.onNode(
                        hasContentDescription("Insert a macro") or hasContentDescription("マクロを挿入")
                    ).performClick()
                    compose.onNode(hasText("\${EXT}")).performScrollTo().performClick()
                    val expected = "AB\${year}EF.\${EXT}"
                    compose.onNode(
                        field
                    ).assert(
                        SemanticsMatcher.expectValue(
                            SemanticsProperties.EditableText,
                            androidx.compose.ui.text.AnnotatedString(expected)
                        )
                    )
                    compose.onNode(ok).performClick()
                    compose.waitUntil(15_000) { store.load()?.output?.nameTemplate == expected }
                    compose.onNode(hasText("Folder in Pictures") or hasText("Pictures 内のフォルダ")).performClick()
                    compose.onNode(field).performTextReplacement("../invalid")
                    compose.onNode(ok).assertIsNotEnabled()
                    compose.onNode(field).performTextReplacement("")
                    compose.onNode(ok).assertIsEnabled()
                    compose.onNode(field).performTextReplacement("Trips/2026")
                    compose.onNode(ok).assertIsEnabled()
                    scenario.onActivity { it.viewModel.uiState.updateBusyReason(BusyReason.EDITING_TABLE) }
                    compose.onNode(ok).assertIsNotEnabled()
                    scenario.onActivity { it.viewModel.uiState.clearBusyReason(BusyReason.EDITING_TABLE) }
                    compose.onNode(ok).assertIsEnabled()
                    scenario.recreate()
                    compose.onNode(
                        field
                    ).assert(
                        SemanticsMatcher.expectValue(
                            SemanticsProperties.EditableText,
                            androidx.compose.ui.text.AnnotatedString("Trips/2026")
                        )
                    )
                    compose.onNode(ok).performClick()
                    compose.waitUntil(15_000) { folderPref.value == "Trips/2026" }
                    scenario.recreate()
                    compose.waitUntil(15_000) {
                        var restored = false
                        scenario.onActivity { restored = it.loadedUiState?.table?.output?.nameTemplate == expected }
                        restored
                    }
                }
            } finally {
                folderPref.set(previousFolder)
                MainActivity.projectDirectoryOverride = null
                project.deleteRecursively()
            }
        }
    }
}
