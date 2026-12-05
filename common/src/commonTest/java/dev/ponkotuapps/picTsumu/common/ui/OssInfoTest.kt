@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.ui.dialog.parseOssCatalog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

internal class OssInfoTest : FreeSpec({
    "OSS 情報は表示用タイトルとライセンスを読み、未知の項目を無視する" {
        val items = parseOssCatalog(
            """{
          "schemaVersion": 1,
          "dependencies": [{"title":"androidx.collection:collection", "version":"1.5.0",
            "name":"collections", "group":"androidx.collection", "artifact":"collection",
            "licenses":[{"name":"Apache 2.0","url":"https://example.org/license"}]}]
        }"""
        )
        items.single().title shouldBe "androidx.collection:collection"
        items.single().name shouldBe "collections"
        items.single().licenses.single().url shouldBe "https://example.org/license"
    }
})
