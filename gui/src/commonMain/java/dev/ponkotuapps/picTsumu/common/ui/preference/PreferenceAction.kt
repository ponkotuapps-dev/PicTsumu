package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.icon.PlayArrowIcon
import me.zhanghai.compose.preference.Preference

/**
 * ボタンのように使える設定行。
 * 始端に play_arrow 図柄がつく
 */
@Composable
fun PreferenceAction(
    title: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null,
    subtitleRenderer: @Composable (AnnotatedString) -> Unit = { Text(it) },
    showActionIcon: Boolean = true,
) = Preference(
    title = { Text(title) },
    summary = subtitle?.let { { subtitleRenderer(AnnotatedString(it)) } },
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    onClick = onClick,
    enabled = enabled,
    icon = if (showActionIcon) {
        {
            Icon(
                PlayArrowIcon,
                contentDescription = null,
                modifier = Modifier.testTag("preference-action-icon")
            )
        }
    } else {
        null
    },
)
