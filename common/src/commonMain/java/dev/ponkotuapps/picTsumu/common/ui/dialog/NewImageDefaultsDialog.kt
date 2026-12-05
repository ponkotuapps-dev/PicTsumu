package dev.ponkotuapps.picTsumu.common.ui.dialog

import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

/** 新規画像の既定値編集から既存画像への反映確認まで、順番に待機する。 */
internal suspend fun ContentRegistry.editDefaults(
    old: ProjectTable.ImageSettings,
    currentTable: () -> ProjectTable,
    enabled: Boolean,
): Triple<ProjectTable.ImageSettings, Boolean, ProjectTable>? {
    val new = await<ProjectTable.ImageSettings?> { finish ->
        CellSettingsDialog(
            ProjectTable.Cell(0, 0, "/defaults", settings = old), null, showImage = false,
            enabled = enabled && LocalDialogEditingEnabled.current,
            onDismiss = { finish(null) }, onConfirm = finish,
        )
    } ?: return null
    if (old == new) return null
    val snapshot = currentTable().detached()
    val apply = if (snapshot.cells.isEmpty()) false else await<Boolean?> { finish ->
        ConfirmDefaultsDialog(old, new, snapshot, enabled && LocalDialogEditingEnabled.current, finish)
    } ?: return null
    return Triple(new, apply, snapshot)
}

/** 既存画像にも変更した項目を適用するか選ぶ。 */
@Composable
private fun ConfirmDefaultsDialog(
    old: ProjectTable.ImageSettings,
    new: ProjectTable.ImageSettings,
    snapshot: ProjectTable,
    enabled: Boolean,
    finish: (Boolean?) -> Unit,
) {
    val labels = listOfNotNull(
        Res.string.pref_cell_padding_left.takeIf { new.padding.left != old.padding.left },
        Res.string.pref_cell_padding_top.takeIf { new.padding.top != old.padding.top },
        Res.string.pref_cell_padding_right.takeIf { new.padding.right != old.padding.right },
        Res.string.pref_cell_padding_bottom.takeIf { new.padding.bottom != old.padding.bottom },
        Res.string.pref_cell_background.takeIf { new.backgroundArgb != old.backgroundArgb },
        Res.string.pref_cell_size_limit_mode.takeIf { new.sizeLimit != old.sizeLimit },
    )
    ScrollableSettingsDialog(
        onDismissRequest = { finish(null) },
        scrollTag = "cell-defaults-confirmation-scroll",
        content = {
            Text(stringResource(Res.string.cell_defaults_confirmation, snapshot.cells.size.toString()))
            Spacer(Modifier.height(8.dp))
            labels.forEach { Text("• " + stringResource(it)) }
        },
        footer = {
            TextButton(enabled = enabled, onClick = { finish(true) }) { Text(stringResource(Res.string.apply_to_existing)) }
            TextButton(enabled = enabled, onClick = { finish(false) }) { Text(stringResource(Res.string.defaults_only)) }
            TextButton(onClick = { finish(null) }) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
