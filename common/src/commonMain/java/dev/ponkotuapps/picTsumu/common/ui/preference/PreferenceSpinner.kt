package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.michaelflisar.composepreferences.core.classes.Dependency
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetup
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetupDefaults
import com.michaelflisar.composepreferences.core.scopes.PreferenceScope
import com.michaelflisar.composepreferences.screen.list.PreferenceList

/** 現在値の実測幅に合わせ、ComposePreferencesの固定96dpのスピナー幅を上書きする。 */
@Composable
internal fun <T> PreferenceScope.PreferenceSpinner(
    value: T,
    onValueChange: (T) -> Unit,
    items: List<T>,
    title: String,
    enabled: Dependency = Dependency.Enabled,
    subtitle: String? = null,
    itemTextProvider: @Composable (T) -> String = { it.toString() },
) {
    val selectedText = itemTextProvider(value)
    val textWidth = with(LocalDensity.current) {
        rememberTextMeasurer().measure(
            text = selectedText,
            style = MaterialTheme.typography.labelMedium,
            softWrap = false,
            maxLines = 1,
        ).size.width.toDp()
    }
    // 矢印の24dpと丸め誤差分を確保し、狭い画面では項目名の幅も残す。
    val trailingWidth = (textWidth + 25.dp)
        .coerceAtMost(LocalPreferencePanelWidth.current * 0.55f)
    PreferenceList(
        style = PreferenceList.Style.Spinner,
        value = value, onValueChange = onValueChange, items = items,
        title = title, subtitle = subtitle, enabled = enabled,
        itemTextProvider = itemTextProvider,
        itemSetup = PreferenceItemSetup(
            trailingContentSize = PreferenceItemSetupDefaults.trailingContentSize(trailingWidth),
        ),
    )
}
