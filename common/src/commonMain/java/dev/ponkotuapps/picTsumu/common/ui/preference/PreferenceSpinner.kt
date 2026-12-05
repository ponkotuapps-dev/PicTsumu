package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toString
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

private const val MAX_TRAILING_WIDTH_FRACTION = 0.55f
private const val ARROW_LEFT_FRACTION = 0.25f
private const val ARROW_RIGHT_FRACTION = 0.75f
private const val ARROW_CENTER_FRACTION = 0.5f
private const val ARROW_TOP_FRACTION = 0.4f
private const val ARROW_BOTTOM_FRACTION = 0.65f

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
        rememberTextMeasurer().measure(
            selectedText,
            style = MaterialTheme.typography.bodyLarge,
            softWrap = false,
            maxLines = 1
        ).size.width.toDp()
    }
    val trailingWidth = (textWidth + 25.dp).coerceAtMost(
        LocalPreferencePanelWidth.current * MAX_TRAILING_WIDTH_FRACTION
    )
    val color = appColors().fgMain.enableAlpha(enabled)
    Preference(
        title = { Text(title, Modifier.fillMaxWidth()) },
        summary = subtitle?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = { expanded = true },
        widgetContainer = {
            Box(Modifier.padding(start = 8.dp)) {
                Row(Modifier.width(trailingWidth), verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedText, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge)
                    Canvas(Modifier.size(24.dp)) {
                        drawPath(
                            Path().apply {
                                moveTo(size.width * ARROW_LEFT_FRACTION, size.height * ARROW_TOP_FRACTION)
                                lineTo(size.width * ARROW_RIGHT_FRACTION, size.height * ARROW_TOP_FRACTION)
                                lineTo(size.width * ARROW_CENTER_FRACTION, size.height * ARROW_BOTTOM_FRACTION)
                                close()
                            },
                            color
                        )
                    }
                }
                DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                    items.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(itemTextProvider(item)) },
                            modifier = Modifier.semantics { selected = item == value }.then(
                                if (item == value) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                            onClick = {
                                expanded = false
                                if (enabled) onValueChange(item)
                            },
                        )
                    }
                }
            }
        },
    )
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
}
