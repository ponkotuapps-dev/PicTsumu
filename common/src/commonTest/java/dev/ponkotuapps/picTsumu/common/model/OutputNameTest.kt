@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDateTime
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class OutputNameTest : FreeSpec() {
    private val time = LocalDateTime(2024, 2, 29, 23, 59, 58)
    private val png = ".png"
    init {
        "macrosUseOneSnapshotAndLeaveOtherDollarSigns" {
            val template = "\${date}_\${time}_\${datetime}_\${year}\${month}\${day}_\${hour}\${minute}\${second}"
            OutputName.candidate(template, time, png) { false } shouldBe
                "20240229_235958_20240229_235958_20240229_235958.png"
            OutputName.candidate("price$-\${}-\${date", time, png) { false } shouldBe "price$-$-$-date.png"
            OutputName.candidate("\$\${date}", time, png) { false } shouldBe "$20240229.png"
            OutputName.candidate("a{b}", time, png) { false } shouldBe "a-b-.png"
            OutputName.candidate("a/\\:*?\"<>|{}---b", time, png) { false } shouldBe "a-b.png"
            OutputName.candidate("a\u0000\u007fb", time, png) { false } shouldBe "a-b.png"
            shouldThrow<IllegalArgumentException> { LocalDateTime(2023, 2, 29, 0, 0, 0) }
        }
        "serialAndOrdinaryConflictsChooseAvailableCandidates" {
            (
                OutputName.candidate("pic_\${serial:3}", time, png) {
                    it in setOf("pic_001.png", "pic_002.png")
                }
                ) shouldBe ("pic_003.png")
            (OutputName.candidate("pic", time, png) { it in setOf("pic.png", "pic (1).png") }) shouldBe ("pic (2).png")
            (OutputName.candidate("p_\${serial}_\${serial:2}", time, ".jpg") { false }) shouldBe ("p_1_01.jpg")
        }
        "known extension is normalized and mismatches are rejected" {
            OutputName.candidate("photo.PNG", time, ".png") { false } shouldBe "photo.png"
            OutputName.candidate("photo.jpeg", time, ".jpg") { false } shouldBe "photo.jpg"
            OutputName.candidate("photo.png", time, ".png") { it == "photo.png" } shouldBe "photo (1).png"
            shouldThrow<IllegalArgumentException> { OutputName.candidate("photo.webp", time, ".png") { false } }
            shouldThrow<IllegalArgumentException> { OutputName.candidate(".png", time, ".png") { false } }
            OutputName.candidate("photo.png", time, "") { false } shouldBe "photo.png"
        }
        "extension macros follow the format and preserve case" {
            for (extension in listOf("png", "jpg", "webp")) {
                val suffix = ".$extension"
                val upper = extension.uppercase()
                OutputName.candidate("photo.\${ext}", time, suffix) { false } shouldBe "photo.$extension"
                OutputName.candidate("photo.\${EXT}", time, suffix) { false } shouldBe "photo.$upper"
                OutputName.candidate("photo.\${EXT}", time, suffix) { it == "photo.$upper" } shouldBe "photo (1).$upper"
                OutputName.candidate("photo-\${EXT}-\${ext}", time, suffix) { false } shouldBe
                    "photo-$upper-$extension.$extension"
                OutputName.candidate(ProjectTable.OutputSettings().nameTemplate, time, suffix) {
                    it == "PicTsumu-20240229_235958-1.$extension"
                } shouldBe "PicTsumu-20240229_235958-2.$extension"
            }
            ProjectTable.OutputSettings().nameTemplate shouldBe "PicTsumu-\${datetime}-\${serial}.\${ext}"
            shouldThrow<IllegalArgumentException> { OutputName.candidate("photo.\${ext}", time) { false } }
            shouldThrow<IllegalArgumentException> { OutputName.candidate(".\${EXT}", time, png) { false } }
        }
        "unknownMacroErrorIncludesItsName" {
            val error =
                shouldThrow<IllegalArgumentException> { OutputName.candidate("\${unknown}", time, png) { false } }
            error.message shouldBe "unknown macro \${unknown}"
        }
        "invalidNamesAreRejected" {
            for (template in listOf(
                "\${unknown}", "\${serial:xyz}", "\${serial:0}", "\${serial:999}", "CON", "Lpt1.txt",
                "a.", "a ", ""
            )) {
                withClue(
                    template
                ) { shouldThrow<IllegalArgumentException> { OutputName.candidate(template, time, png) { false } } }
            }
            shouldThrow<IllegalArgumentException> { OutputName.candidate("file", time, "/bad") { false } }
            val error = shouldThrow<IllegalArgumentException> { OutputName.candidate("CON", time, png) { false } }
            error.message shouldBe "reserved filename: CON"
        }
    }
}
