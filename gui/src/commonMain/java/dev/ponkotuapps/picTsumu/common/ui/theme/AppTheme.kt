package dev.ponkotuapps.picTsumu.common.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/** 共通の配色と Material 3 テーマを同じ Composition に供給する。 */
@Composable
fun AppTheme(colors: AppColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(colorScheme = remember(colors) { colors.materialColorScheme() }, content = content)
    }
}
