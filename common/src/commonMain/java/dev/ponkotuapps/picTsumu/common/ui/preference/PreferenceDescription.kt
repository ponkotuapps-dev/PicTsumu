package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.zhanghai.compose.preference.Preference

/** 読み取り専用の情報行。 */
@Composable
fun PreferenceDescription(
    title: String,
    subtitle: String? = null
) = Preference(
    title = { Text(title) },
    summary = subtitle?.let { { Text(it) } },
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
)
