@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher

/** Match the cell's own position, not a position mentioned in its merged-range description. */
internal fun hasCellPosition(row: Int, column: Int): SemanticsMatcher =
    SemanticsMatcher("Cell position $row,$column") { node ->
        val positions = setOf("Row $row, column $column", "$row 行目、$column 列目")
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { description ->
            description in positions || positions.any { description.startsWith("$it. ") }
        }
    }
