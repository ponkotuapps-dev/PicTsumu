package dev.ponkotuapps.picTsumu.common.pref

import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ImageFileFormat
import dev.ponkotuapps.picTsumu.common.model.insertImage
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top

class AppPrefTest : FreeSpec({
    "encoding defaults are explicit for all output formats" {
        val pref = AppPref(PrefStoreMock())
        pref.outImageQuality.value shouldBe 92
        pref.outWebpQuality.value shouldBe 85
        pref.outPngCompression.value shouldBe 6
        pref.defaultOutputSettings().pngCompressionLevel shouldBe 6
    }

    "preview pixel limit defaults to 4096 squared and persists" {
        val store = PrefStoreMock()
        val pref = AppPref(store)
        pref.previewMaxPixels.value shouldBe 4096L * 4096L
        pref.previewMaxPixels.set(1_000_000L)
        AppPref(store).previewMaxPixels.value shouldBe 1_000_000L
    }

    "durable default image settings are written together" {
        val store = PrefStoreMock()
        val pref = AppPref(store)
        val settings = ProjectTable.ImageSettings(padding = ProjectTable.Padding(1, 2, 3, 4), backgroundArgb = 0xff123456,
            sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 100))
        pref.writeDefaultImageSettingsDurably(settings)
        pref.defaultImageSettings() shouldBe settings
        val before = store.all().value
        val result = runCatching { pref.writeDefaultImageSettingsDurably(settings.copy(padding = ProjectTable.Padding(-1, 0, 0, 0))) }
        result.isFailure shouldBe true
        store.all().value shouldBe before
    }

    "アプリとセル既定値をストアから復元する" {
        val store = PrefStoreMock()
        val prefs = AppPref(store)
        prefs.sendUsageStatistics.value shouldBe true
        prefs.cellSizeLimitMode.value shouldBe ProjectTable.LimitMode.NONE
        prefs.cellSizeLimitValue.value shouldBe null
        prefs.cellPaddingTop.titleId shouldBe Res.string.pref_cell_padding_top
        prefs.cellPaddingTop.set(12)
        prefs.cellSizeLimitMode.set(ProjectTable.LimitMode.LONG_WITHIN)
        prefs.cellSizeLimitValue.set(800)
        val reopened = AppPref(store)
        reopened.cellPaddingTop.value shouldBe 12L
        reopened.cellSizeLimitMode.value shouldBe ProjectTable.LimitMode.LONG_WITHIN
        reopened.cellSizeLimitValue.value shouldBe 800L
        reopened.cellPaddingBottom.value shouldBe 0L
    }
    "既定値を画像にコピーし後の変更から独立させる" {
        val prefs = AppPref(PrefStoreMock())
        prefs.cellPaddingLeft.set(12)
        prefs.cellSizeLimitMode.set(ProjectTable.LimitMode.LONG_WITHIN)
        prefs.cellSizeLimitValue.set(800)
        prefs.emptyRowHeight.set(4)
        prefs.emptyColumnWidth.set(5)
        val settings = prefs.defaultImageSettings()
        val table = ProjectTable(0, 1, 1, emptyList(), emptyList()).insertImage(0, 0, "/image", settings)
        prefs.cellPaddingLeft.set(20)
        prefs.cellSizeLimitValue.set(400)
        table.cells.single().settings.padding.left shouldBe 12L
        table.cells.single().settings.sizeLimit shouldBe ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 800)
        prefs.layoutOptions() shouldBe LayoutOptions(4f, 5f)
    }
    "新しい表の出力既定値は形式と品質をコピーする" {
        val prefs = AppPref(PrefStoreMock())
        prefs.outImageFormat.set(ImageFileFormat.WebP)
        prefs.outWebpQuality.set(100)
        prefs.outPngCompression.set(4)
        val output = prefs.defaultOutputSettings()
        output.format shouldBe ProjectTable.OutputFormat.WEBP
        output.webpQuality shouldBe 100
        output.pngCompressionLevel shouldBe 4
        prefs.outWebpQuality.set(50)
        output.webpQuality shouldBe 100
    }
    "アーカイブの設定復元では出力設定を保持する" {
        val source = AppPref(PrefStoreMock())
        source.language.set(AppLanguage.Japanese)
        source.emptyRowHeight.set(25)
        source.cellPaddingTop.set(9)
        val destination = AppPref(PrefStoreMock())
        destination.language.set(AppLanguage.English)
        destination.theme.set(AppTheme.Dark)
        destination.sendUsageStatistics.set(false)
        destination.cellPaddingTop.set(3)
        destination.outImageFormat.set(ImageFileFormat.WebP)
        destination.outWebpQuality.set(31)
        destination.desktopOutputFolder.set("/keep")
        destination.restoreArchiveSettingsDurably(source.archiveSettings())
        destination.language.value shouldBe AppLanguage.English
        destination.theme.value shouldBe AppTheme.Dark
        destination.sendUsageStatistics.value shouldBe false
        destination.emptyRowHeight.value shouldBe 25L
        destination.cellPaddingTop.value shouldBe 3L
        destination.outImageFormat.value shouldBe ImageFileFormat.WebP
        destination.outWebpQuality.value shouldBe 31
        destination.desktopOutputFolder.value shouldBe "/keep"
    }
})
