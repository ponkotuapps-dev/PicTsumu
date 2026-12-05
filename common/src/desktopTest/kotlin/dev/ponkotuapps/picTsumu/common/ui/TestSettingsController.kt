package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.SettingsController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import io.mockk.mockk

/** 設定 UI 試験用の境界。実際の履歴表示を使う試験には実 DB を渡す。 */
internal class TestSettingsController(
    parent: PicTsumuController,
    failureDatabase: () -> FailureDatabase,
    private val load: suspend () -> List<String> = { emptyList() },
    private val onRefresh: () -> Unit = {},
    private val onClear: () -> Unit = {},
    private val platformSettings: @Composable (Boolean) -> Unit = {},
    private val appearanceSettings: @Composable (Boolean) -> Unit = {},
    private val historyAction: (() -> Unit)? = null,
) : SettingsController(parent, failureDatabase) {
    override suspend fun loadOssInfo(): List<String> = load()

    @Composable
    override fun AppearanceSettings(enabled: Boolean) = appearanceSettings(enabled)

    @Composable
    override fun PlatformSettings(enabled: Boolean) = platformSettings(enabled)

    override fun onFailureHistory() {
        if (historyAction != null) historyAction.invoke() else super.onFailureHistory()
    }

    override fun inspectTemporaryWork(clear: Boolean) {
        if (clear) onClear() else onRefresh()
    }

    override fun inspectWork(clear: Boolean, onDeferred: () -> Unit): Long =
        error("UI test uses explicit inspection callbacks")
}

/** 単独の設定画面を、本番と同じ Controller API に接続する。 */
@Composable
internal fun TestSettingsScreen(
    preferences: AppPref,
    temporaryWorkBytes: Long?,
    loadOssInfo: suspend () -> List<String>,
    onRefreshTemporaryWork: () -> Unit,
    onClearTemporaryWork: () -> Unit,
    onFailureHistory: () -> Unit,
    platformSettings: @Composable (Boolean) -> Unit = {},
    appearanceSettings: @Composable (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val parent = remember(preferences, scope) {
        PicTsumuController(
            uiState = PicTsumuUiState(preferences = preferences, queueScope = scope).apply {
                this.temporaryWorkBytes = temporaryWorkBytes
            },
            preferences = preferences,
            dispatchers = testDispatchers,
            dialogContext = scope.coroutineContext,

            createTableController = { mockk() },
            createSaveController = { mockk() },
            createSettingsController = {
                TestSettingsController(
                    it,
                    failureDatabase = { mockk() },
                    load = loadOssInfo,
                    onRefresh = onRefreshTemporaryWork,
                    onClear = onClearTemporaryWork,
                    historyAction = onFailureHistory,
                    platformSettings = platformSettings,
                    appearanceSettings = appearanceSettings,
                )
            },
            createAdvancedController = { mockk() },
            createDialogController = { mockk() },
            createOperationController = { TestOperationController(it) },
            onDialogFailure = {},
        )
    }
    CompositionLocalProvider(
        LocalContentRegistry provides parent.contentRegistry,
        LocalDialogScope provides parent.dialogScope,
        LocalDialogEditingEnabled provides !parent.uiState.snapshot.collectAsState().value.isBusy,
    ) {
        SettingsScreen(parent.settingsController, windowProgressKind = null)
        parent.contentRegistry.Compose()
    }
}
