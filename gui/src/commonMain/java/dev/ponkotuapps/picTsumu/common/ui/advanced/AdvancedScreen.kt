package dev.ponkotuapps.picTsumu.common.ui.advanced

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import dev.ponkotuapps.picTsumu.common.model.AdvancedController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_export_description
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.archive_import_description
import dev.ponkotuapps.picTsumu.common.resources.archive_section
import dev.ponkotuapps.picTsumu.common.resources.help_developer_site
import dev.ponkotuapps.picTsumu.common.resources.help_embedded
import dev.ponkotuapps.picTsumu.common.resources.help_official_site
import dev.ponkotuapps.picTsumu.common.resources.help_online
import dev.ponkotuapps.picTsumu.common.resources.help_section
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSection
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceTab
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AdvancedScreen(
    advancedController: AdvancedController,
    windowProgressKind: WindowProgressKind?,
) {
    val snapshot = advancedController.picTsumuController.uiState.snapshot.collectAsState().value
    val enabled = !snapshot.isBusy && windowProgressKind == null

    PreferenceTab("advanced-scroll", "advanced-content") {
        PreferenceSection(stringResource(Res.string.help_section)) {
            for ((textId, getUri: suspend () -> String) in arrayOf(
                Res.string.help_embedded to suspend {
                    advancedController.embeddedHelpUri()
                },
                Res.string.help_online to suspend {
                    "https://pictsumu.ponkotuapps.dev/help/?la={lang}&theme={theme}"
                },
                Res.string.help_official_site to suspend {
                    "https://pictsumu.ponkotuapps.dev/"
                },
                Res.string.help_developer_site to suspend {
                    "https://ponkotuapps.dev/"
                },
            )) {
                PreferenceAction(
                    enabled = enabled,
                    title = stringResource(textId),
                    onClick = {
                        advancedController.picTsumuController.dialogScope.launch {
                            try {
                                advancedController.picTsumuController
                                    .openBrowser(getUri())
                            } catch (ex: Throwable) {
                                if (ex is CancellationException) throw ex
                                // TODO 失敗通知
                            }
                        }
                    },
                )
            }
        }
        PreferenceSection(stringResource(Res.string.archive_section)) {
            PreferenceAction(
                title = stringResource(Res.string.archive_export),
                subtitle = stringResource(Res.string.archive_export_description),
                onClick = advancedController::onExport,
                enabled = enabled,
            )
            PreferenceAction(
                title = stringResource(Res.string.archive_import),
                subtitle = stringResource(Res.string.archive_import_description),
                onClick = advancedController::onImport,
                enabled = enabled,
            )
        }
    }
}
