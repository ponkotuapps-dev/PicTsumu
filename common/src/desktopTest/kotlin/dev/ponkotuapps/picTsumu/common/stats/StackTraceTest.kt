@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.stats

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

/** 例外記録用スタックの結合と置換を検証する。 */
internal class StackTraceTest : FreeSpec({
    "元のスタックを保持し、記録側だけを除外して既存の記録箇所を置換する" {
        val origin = StackTraceElement("example.Origin", "run", "Origin.kt", 1)
        val excluded = StackTraceElement("ignored.Class", "call", "Class.kt", 2)
        val first = StackTraceElement("example.First", "record", "First.kt", 3)
        val second = StackTraceElement("example.Second", "record", "Second.kt", 4)
        val merged = mergeStackTrace(arrayOf(origin, excluded), arrayOf(excluded, first), listOf(" ignored. "))!!
        merged.count { it == excluded } shouldBe 1
        merged.take(2) shouldBe listOf(origin, excluded)
        val updated = mergeStackTrace(merged, arrayOf(second))!!
        updated.size shouldBe 4
        updated.take(2) shouldBe listOf(origin, excluded)
        updated.last() shouldBe second
        updated.contains(first) shouldBe false
    }
    "書き換えが無視される例外は元のまま返す" {
        val original = object : RuntimeException("original", null, true, false) {}
        val replacement = arrayOf(StackTraceElement("example.Call", "run", "Call.kt", 1))
        val result = original.replaceStackTrace(replacement)
        (result === original) shouldBe true
        result.stackTrace.isEmpty() shouldBe true
    }
    "設定時に例外を投げる場合は元の例外をラップする" {
        val original = object : RuntimeException("original") {
            override fun setStackTrace(stackTrace: Array<out StackTraceElement>) {
                throw UnsupportedOperationException("read only")
            }
        }
        val replacement = arrayOf(StackTraceElement("example.Call", "run", "Call.kt", 1))
        val result = original.replaceStackTrace(replacement)
        (result.cause === original) shouldBe true
        result.stackTrace.toList() shouldBe replacement.toList()
    }
    "空または null のスタックは元の例外を返す" {
        val original = IllegalStateException("original")
        (original.replaceStackTrace(null) === original) shouldBe true
        (original.replaceStackTrace(emptyArray()) === original) shouldBe true
    }
    "書き換え可能な例外は元のインスタンスを使う" {
        val original = IllegalStateException("original")
        val replacement = arrayOf(StackTraceElement("example.Call", "run", "Call.kt", 1))
        (original.replaceStackTrace(replacement) === original) shouldBe true
        original.stackTrace.toList() shouldBe replacement.toList()
    }
})
