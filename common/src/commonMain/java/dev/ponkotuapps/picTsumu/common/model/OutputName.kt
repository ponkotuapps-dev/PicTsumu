package dev.ponkotuapps.picTsumu.common.model

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number

private const val YEAR_DIGITS = 4
private const val MAX_SERIAL_DIGITS = 9
private const val MAX_FILENAME_LENGTH = 255
private const val DEVICE_NAME_LENGTH = 4
private const val MAX_SERIAL_ATTEMPTS = 100_000

/** Produces a candidate only; the platform must still publish without replacing existing files. */
object OutputName {
    /** 空でない名前を持つ ${...} だけをマクロとして扱う。 */
    private val reExpand = """\$\{([^{}]+)\}""".toRegex()
    private val reSerialColon = """serial:([0-9]+)""".toRegex()

    /** 数値の桁揃え */
    private fun Int.padStart(width: Int, padChar: Char = '0') =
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
        serial: Int,
        suffix: String,
    ): Pair<String, Boolean> {
        val date = time.year.padStart(YEAR_DIGITS) +
            time.month.number.padStart(2) +
            time.day.padStart(2)
        val timeStr = time.hour.padStart(2) +
            time.minute.padStart(2) +
            time.second.padStart(2)
        val extension = suffix.removePrefix(".").lowercase()
        val values = mapOf(
            "date" to date,
            "time" to timeStr,
            "datetime" to "${date}_$timeStr",
            "year" to time.year.padStart(YEAR_DIGITS),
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
                    require(width != null && width in 1..MAX_SERIAL_DIGITS) { "invalid serial width" }
                    hasSerial = true
                    serial.padStart(width)
                }
                content == "ext" || content == "EXT" -> {
                    require(
                        extension in setOf("png", "jpg", "webp")
                    ) { "extension macro requires an image output format" }
                    if (content == "EXT") extension.uppercase() else extension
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
        require(
            name.none { it.isISOControl() || it in "<>:\"/\\|?*" }
        ) { "invalid filename character: $name" }
        require(
            name.length <= MAX_FILENAME_LENGTH && name.encodeToByteArray().size <= MAX_FILENAME_LENGTH
        ) { "filename too long: $name" }
        val stem = name.substringBefore('.').trimEnd(' ').uppercase()
        require(
            stem !in setOf("CON", "PRN", "AUX", "NUL") && !(
                stem.length == DEVICE_NAME_LENGTH && stem.dropLast(1) in setOf("COM", "LPT") &&
                    stem.last() in '1'..'9'
                )
        ) { "reserved filename: $name" }
    }

    /**
     * ファイルパスのbaseNameとして利用できる文字列に変換する
     * - Windowsでの使用禁止文字
     * - ディレクトリセパレータ
     * - 中括弧 `{`,`}`
     * - それらを - に置き換え、連続する`-`は `-`１つにまとめる
     */
    private fun String.sanitize(): String {
        return map { character ->
            if (character.isISOControl() || character in "<>:\"/\\|?*{}") '-' else character
        }.joinToString("").replace(Regex("-+"), "-")
    }

    /** アーカイブに共通の名前を生成する。 */
    fun archiveCandidate(time: LocalDateTime, exists: (String) -> Boolean): String =
        candidate("PicTsumu-\${date}-\${time}", time, ".zip", exists)

    fun candidate(
        // Filename template, optionally including the output extension.
        template: String,
        time: LocalDateTime,
        // such as ".png", ".jpg", or empty string
        suffix: String = "",
        exists: (String) -> Boolean,
    ): String {
        require(template.isNotEmpty() && template.length <= ProjectTable.MAX_NAME_TEMPLATE_LENGTH)
        for (serial in 1..MAX_SERIAL_ATTEMPTS) {
            val (expanded, hasSerial) = expand(template, time, serial, suffix)
            val sanitized = expanded.sanitize()
            val lower = sanitized.lowercase()
            val knownExtension = listOf(".jpeg", ".webp", ".png", ".jpg").firstOrNull { lower.endsWith(it) }
            val baseName = if (suffix.isNotEmpty() && knownExtension != null) {
                val expected = suffix.lowercase()
                val compatible = knownExtension == expected || (expected == ".jpg" && knownExtension == ".jpeg") ||
                    (expected == ".jpeg" && knownExtension == ".jpg")
                require(compatible) { "filename extension $knownExtension does not match $suffix" }
                sanitized.dropLast(knownExtension.length)
            } else {
                sanitized
            }
            validate(baseName)
            // Preserve the explicitly requested uppercase extension; literal extensions
            // continue to be normalized as before.
            val outputSuffix = when {
                knownExtension != null && template.endsWith("\${EXT}") -> suffix.uppercase()
                knownExtension != null && template.endsWith("\${ext}") -> suffix.lowercase()
                else -> suffix
            }
            val name = baseName + (if (!hasSerial && serial > 1) " (${serial - 1})" else "") + outputSuffix
            validate(name)
            if (!exists(name)) return name
        }
        error("no available filename within candidate limit")
    }
}
