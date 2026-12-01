package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

/** 新規画像の既定値を編集し、既存画像にも変更項目を適用するか確認する。 */
@Composable
internal fun NewImageDefaultsDialog(
    old: ProjectTable.ImageSettings,
    currentTable: () -> ProjectTable,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onUpdate: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit,
) {
    var pending by remember { mutableStateOf<Pair<ProjectTable.ImageSettings, ProjectTable>?>(null) }
    val confirmation = pending
    if (confirmation == null) {
        CellSettingsDialog(
            ProjectTable.Cell(0, 0, "/defaults", settings = old), null, showImage = false, enabled = enabled,
            onDismiss = onDismiss,
            onConfirm = { new ->
                if (old == new) onDismiss()
                else {
                    val snapshot = currentTable().detached()
                    if (snapshot.cells.isEmpty()) {
                        onDismiss()
                        onUpdate(new, old, false, snapshot)
                    } else pending = new to snapshot
                }
            },
        )
    } else {
        val (new, snapshot) = confirmation
        val labels = listOfNotNull(
            Res.string.pref_cell_padding_left.takeIf { new.padding.left != old.padding.left },
            Res.string.pref_cell_padding_top.takeIf { new.padding.top != old.padding.top },
            Res.string.pref_cell_padding_right.takeIf { new.padding.right != old.padding.right },
            Res.string.pref_cell_padding_bottom.takeIf { new.padding.bottom != old.padding.bottom },
            Res.string.pref_cell_background.takeIf { new.backgroundArgb != old.backgroundArgb },
            Res.string.pref_cell_size_limit_mode.takeIf { new.sizeLimit != old.sizeLimit },
        )
        AlertDialog(
            onDismissRequest = onDismiss,
            text = {
                Column(Modifier.heightIn(max = 300.dp).dragVerticalScroll()) {
                    Text(stringResource(Res.string.cell_defaults_confirmation, snapshot.cells.size.toString()))
                    Spacer(Modifier.height(8.dp))
                    labels.forEach { Text("• " + stringResource(it)) }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(enabled = enabled, onClick = {
                        onDismiss()
                        onUpdate(new, old, true, snapshot)
                    }) { Text(stringResource(Res.string.apply_to_existing)) }
                    TextButton(enabled = enabled, onClick = {
                        onDismiss()
                        onUpdate(new, old, false, snapshot)
                    }) { Text(stringResource(Res.string.defaults_only)) }
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                }
            },
        )
    }
}
