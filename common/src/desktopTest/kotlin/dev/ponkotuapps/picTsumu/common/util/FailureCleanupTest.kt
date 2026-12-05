@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import java.io.IOException

internal class FailureCleanupTest : FreeSpec({
    "成功時にも後始末を一度実行して戻り値を保持する" {
        var calls = 0
        withCleanup(block = { 42 }, cleanup = { calls++ }) shouldBe 42
        calls shouldBe 1
    }

    "操作失敗と後始末失敗は元の例外とsuppressedに保持する" {
        val primary = IOException("operation")
        val secondary = IllegalStateException("cleanup")
        val result = shouldThrow<IOException> {
            withCleanup(block = { throw primary }, cleanup = { throw secondary })
        }
        (result === primary) shouldBe true
        result.suppressed.toList() shouldBe listOf(secondary)
    }

    "操作成功後の後始末失敗はそのまま伝播する" {
        val failure = IOException("cleanup")
        val result = shouldThrow<IOException> {
            withCleanup(block = { Unit }, cleanup = { throw failure })
        }
        (result === failure) shouldBe true
    }

    "キャンセルの際も後始末を実行し元の取消例外を伝播する" {
        val cancelled = CancellationException("cancelled")
        var cleaned = false
        val result = shouldThrow<CancellationException> {
            withCleanup(block = { throw cancelled }, cleanup = { cleaned = true })
        }
        cleaned shouldBe true
        (result === cancelled) shouldBe true
    }

    "同じ例外の再送出では自己抑制を試みない" {
        val primary = IOException("operation")
        primary.addCleanupFailure { throw primary }
        primary.suppressed.isEmpty() shouldBe true
    }

    "保存データの不正値は元の例外を原因として報告する" {
        val malformed = IllegalArgumentException("bad data")
        val result = shouldThrow<IOException> {
            decodeSavedProject("Invalid saved project") { throw malformed }
        }
        result.cause shouldBe malformed
    }

    "保存データの復号と無関係な例外は不正データ扱いしない" {
        val unexpected = UnsupportedOperationException("unexpected")
        val result = shouldThrow<UnsupportedOperationException> {
            decodeSavedProject("Invalid saved project") { throw unexpected }
        }
        (result === unexpected) shouldBe true
    }
})
