@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.ponkotuapps.picTsumu.common.ui.dialog.insertFileNameMacro
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class FileNameFieldTest : FreeSpec() {
    init {
        "insert replaces selected range and keeps cursor after macro" {
            val input = TextFieldValue("旅😀行", selection = TextRange(3, 1))
            val result = insertFileNameMacro(input, "\${date}")!!
            result.text shouldBe "旅\${date}行"
            result.selection shouldBe TextRange(8)
        }
        "insert at cursor and reject names that exceed the length limit" {
            val input = TextFieldValue("ab", selection = TextRange(1))
            insertFileNameMacro(input, "\${year}")!!.text shouldBe "a\${year}b"
            insertFileNameMacro(TextFieldValue("a".repeat(1024)), "\${year}") shouldBe null
        }
    }
}
