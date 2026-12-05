package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.CoroutineContext

/** Android と Desktop が所有する共通の操作コントローラー。 */
class PicTsumuController(
    val uiState: PicTsumuUiState,
    val preferences: AppPref,
    val dispatchers: DispatcherProvider,
    dialogContext: CoroutineContext,
    createTableController: (PicTsumuController) -> TableController,
    createSaveController: (PicTsumuController) -> SaveController,
    createSettingsController: (PicTsumuController) -> SettingsController,
    createAdvancedController: (PicTsumuController) -> AdvancedController,
    createDialogController: (PicTsumuController) -> DialogController,
    createOperationController: (PicTsumuController) -> OperationController,
    onDialogFailure: (Throwable) -> Unit,
) {
    val contentRegistry = ContentRegistry()
    val dialogScope = createDialogScope(dialogContext, onDialogFailure)
    val tableController by lazy { createTableController(this) }
    val saveController by lazy { createSaveController(this) }
    val settingsController by lazy { createSettingsController(this) }
    val advancedController by lazy { createAdvancedController(this) }
    val dialogController by lazy { createDialogController(this) }
    val operationController by lazy { createOperationController(this) }
    val interactionState: StateFlow<AppInteractionState> get() = operationController.interactionState
}
