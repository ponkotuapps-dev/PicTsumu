package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** 翻訳前のリソースまたは既に確定した文言。非 Composable の派生状態でも保持できる。 */
sealed interface UiText {
    data class Literal(val value: String) : UiText

    /** 引数に別の UiText を含めると、同じ表示言語で解決してから書式に適用する。 */
    data class Resource(val id: StringResource, val arguments: List<Any> = emptyList()) : UiText
}

/** 表示時点の言語でリソースとその引数を解決する。 */
// Compose Resources requires vararg formatting arguments; this is not a rendering hot path.
@Suppress("SpreadOperator")
@Composable
fun UiText.resolve(): String = when (this) {
    is UiText.Literal -> value
    is UiText.Resource -> if (arguments.isEmpty()) {
        stringResource(id)
    } else {
        val resolved = arguments.map { if (it is UiText) it.resolve() else it }
        stringResource(id, *resolved.toTypedArray())
    }
}
