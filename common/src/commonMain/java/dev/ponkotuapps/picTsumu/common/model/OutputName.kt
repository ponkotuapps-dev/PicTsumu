package dev.ponkotuapps.picTsumu.common.model

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number

/** Produces a candidate only; the platform must still publish without replacing existing files. */
object OutputName {
    /** 空でない名前を持つ ${...} だけをマクロとして扱う。 */
    private val reExpand = """\$\{([^{}]+)\}""".toRegex()
    private val reSerialColon = """serial:([0-9]+)""".toRegex()

    /** 数値の桁揃え */
    private fun Int.padStart(width: Int,padChar :Char= '0') =
        toString().padStart(
            length = width,
            padChar = padChar,
        )

    /**
     * テンプレート文字列の展開
     */
    private fun expand(
        template: String,
        time: LocalDateTime,
        serial: Int
    ): Pair<String,Boolean> {
        val date = time.year.padStart(4) +
            time.month.number.padStart(2) +
            time.day.padStart(2)
        val timeStr = time.hour.padStart(2) +
            time.minute.padStart(2) +
            time.second.padStart(2)
        val values = mapOf(
            "date" to date,
            "time" to timeStr,
            "datetime" to "${date}_$timeStr",
            "year" to time.year.padStart(4),
            "month" to time.month.number.padStart(2),
            "day" to time.day.padStart(2),
            "hour" to time.hour.padStart(2),
            "minute" to time.minute.padStart(2),
            "second" to time.second.padStart(2),
        )
        var hasSerial = false
        val result = reExpand.replace(template) { match ->
            val content = match.groupValues[1]
            when {
                content == "serial" -> {
                    hasSerial = true
                    serial.toString()
                }
                content.startsWith("serial:") -> {
                    val width = reSerialColon.matchEntire(content)?.groupValues?.get(1)?.toIntOrNull()
                    require(width != null && width in 1..9) { "invalid serial width" }
                    hasSerial = true
                    serial.padStart(width)
                }
                else -> requireNotNull(values[content]) { $$"unknown macro ${$$content}" }
            }
        }
        return result to hasSerial
    }

    /**
     * ファイルパスの名前として利用可能かチェックして、適切な例外を投げる
     * 例外メッセージに 引数nameを含める
     */
    private fun validate(name: String) {
        require(name.isNotBlank() && !name.endsWith(' ') && !name.endsWith('.')) { "invalid filename: $name" }
        require(name.none { it.code < 32 || it.code in 127..159 || it in "<>:\"/\\|?*" }) { "invalid filename character: $name" }
        require(name.length <= 255 && name.encodeToByteArray().size <= 255) { "filename too long: $name" }
        val stem = name.substringBefore('.').trimEnd(' ').uppercase()
        require(stem !in setOf("CON","PRN","AUX","NUL") && !(stem.length == 4 && stem.take(3) in setOf("COM","LPT") && stem[3] in '1'..'9')) { "reserved filename: $name" }
    }

    /**
     * ファイルパスのbaseNameとして利用できる文字列に変換する
     * - Windowsでの使用禁止文字
     * - ディレクトリセパレータ
     * - 中括弧 `{`,`}`
     * - それらを - に置き換え、連続する`-`は `-`１つにまとめる
     */
    private fun String.sanitize():String{
        return map { character ->
            if (character.code < 32 || character.code in 127..159 || character in "<>:\"/\\|?*{}") '-' else character
        }.joinToString("").replace(Regex("-+"), "-")
    }

    fun candidate(
        // template of base name. do not include directory separator and extension.
        template: String,
        time: LocalDateTime,
        // such as ".png", ".jpg", or empty string
        suffix: String = "",
        exists: (String) -> Boolean,
    ): String {
        require(template.isNotEmpty() && template.length <= 1024)
        for (serial in 1..100_000) {
            val (expanded, hasSerial) = expand(template,time,serial)
            val sanitized = expanded.sanitize()
            val lower = sanitized.lowercase()
            val knownExtension = listOf(".jpeg", ".webp", ".png", ".jpg").firstOrNull { lower.endsWith(it) }
            val baseName = if (suffix.isNotEmpty() && knownExtension != null) {
                val expected = suffix.lowercase()
                val compatible = knownExtension == expected || (expected == ".jpg" && knownExtension == ".jpeg") ||
                    (expected == ".jpeg" && knownExtension == ".jpg")
                require(compatible) { "filename extension $knownExtension does not match $suffix" }
                sanitized.dropLast(knownExtension.length)
            } else sanitized
            validate(baseName)
            val name = baseName + (if (!hasSerial && serial > 1) " (${serial-1})" else "") + suffix
            validate(name)
            if (!exists(name)) return name
        }
        error("no available filename within candidate limit")
    }
}
