@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.ui.save.canSaveWithDestinationSpace
import dev.ponkotuapps.picTsumu.common.ui.save.canSaveWithPreview
import dev.ponkotuapps.picTsumu.common.ui.save.canSaveWithWorkSpace
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class StorageSpaceTest : FreeSpec() {
    init {
        "空き容量を単位の境界と大きな値で表示する" {
            formatStorageSpace(0) shouldBe "0 B"
            formatStorageSpace((1L shl 20) - 1) shouldBe "1048575 B"
            formatStorageSpace(1L shl 20) shouldBe "1 MiB"
            formatStorageSpace((1L shl 30) + (1L shl 29)) shouldBe "1.5 GiB"
            formatStorageSpace(1L shl 40) shouldBe "1 TiB"
            formatStorageSpace(Long.MAX_VALUE) shouldBe "8388607.9 TiB"
            shouldThrow<IllegalArgumentException> { formatStorageSpace(-1) }
        }
        "計測待ちと空き容量ゼロでは保存を開始しない" {
            canSaveWithWorkSpace(true, null) shouldBe false
            canSaveWithWorkSpace(true, Result.success(0L)) shouldBe false
            canSaveWithWorkSpace(true, Result.success(1L)) shouldBe true
            canSaveWithWorkSpace(true, Result.failure(IllegalStateException("unavailable"))) shouldBe true
            canSaveWithWorkSpace(false, null) shouldBe true
        }
        "無効な保存先では保存せず容量の計測失敗とは区別する" {
            canSaveWithDestinationSpace(true, Result.failure(IllegalArgumentException("missing"))) shouldBe false
            canSaveWithDestinationSpace(true, Result.failure(IllegalStateException("unavailable"))) shouldBe true
            canSaveWithDestinationSpace(true, Result.success(0L)) shouldBe false
            canSaveWithDestinationSpace(true, Result.success(1L)) shouldBe true
            canSaveWithDestinationSpace(true, null) shouldBe false
        }
        "プレビューが未完了または失敗した場合は保存しない" {
            canSaveWithPreview(true, false, false, null, true) shouldBe false
            canSaveWithPreview(true, true, true, null, true) shouldBe false
            canSaveWithPreview(true, true, false, "failed", true) shouldBe false
            canSaveWithPreview(true, true, false, null, false) shouldBe false
            canSaveWithPreview(true, true, false, null, true) shouldBe true
            canSaveWithPreview(false, false, false, null, false) shouldBe true
        }
    }
}
