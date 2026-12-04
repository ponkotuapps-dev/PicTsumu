package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import me.zhanghai.compose.preference.Preference

/** 現在値を右側に表示する、外部状態を使うドロップダウン設定行。 */
@Composable
internal fun <T> PreferenceSpinner(
    value: T,
    onValueChange: (T) -> Unit,
    items: List<T>,
    title: String,
    enabled: Boolean = true,
    subtitle: String? = null,
    itemTextProvider: @Composable (T) -> String = { it.toString() },
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = itemTextProvider(value)
    val textWidth = with(LocalDensity.current) {
        rememberTextMeasurer().measure(selectedText, style = MaterialTheme.typography.bodyLarge,
            softWrap = false, maxLines = 1).size.width.toDp()
    }
    val trailingWidth = (textWidth + 25.dp).coerceAtMost(LocalPreferencePanelWidth.current * 0.55f)
    val color = appColors().fgMain.enableAlpha(enabled)
    Preference(
        title = { Text(title, Modifier.fillMaxWidth()) }, summary = subtitle?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled, onClick = { expanded = true },
        widgetContainer = {
            Box(Modifier.padding(start = 8.dp)) {
                Row(Modifier.width(trailingWidth), verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedText, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge)
                    Canvas(Modifier.size(24.dp)) {
                        drawPath(Path().apply {
                            moveTo(size.width * .25f, size.height * .4f)
                            lineTo(size.width * .75f, size.height * .4f)
                            lineTo(size.width * .5f, size.height * .65f)
                            close()
                        }, color)
                    }
                }
                DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                    items.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(itemTextProvider(item)) },
                            modifier = Modifier.semantics { selected = item == value }.then(
                                if (item == value) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                else Modifier,
                            ),
                            onClick = { expanded = false; if (enabled) onValueChange(item) },
                        )
                    }
                }
            }
        },
    )
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
}
