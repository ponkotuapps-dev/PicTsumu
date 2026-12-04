package dev.ponkotuapps.picTsumu.common.util

import androidx.compose.ui.graphics.Color

fun Color.enableAlpha(enabled:Boolean) =
    if(enabled) this else copy(alpha=0.3f)
