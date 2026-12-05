package dev.ponkotuapps.picTsumu.common.model

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** 保存開始時の表・レイアウト設定・保存先。権限待ちでも変化しない。 */
data class SaveJobRequest(val table: ProjectTable, val options: LayoutOptions, val folder: String) {
    val suffix: String
        get() = when (table.output.format) {
            ProjectTable.OutputFormat.PNG -> ".png"
            ProjectTable.OutputFormat.JPEG -> ".jpg"
            ProjectTable.OutputFormat.WEBP -> ".webp"
        }

    /** 保存形式に合わせ、現在時刻と保存先の重複確認で名前を確定する。 */
    fun candidateName(exists: (String) -> Boolean): String =
        OutputName.candidate(
            table.output.nameTemplate,
            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
            suffix,
            exists,
        )

    /** 最終出力の描画計画を作成する。保存先と作業領域の解決は呼出し側が行う。 */
    fun renderPlan(output: String, work: String): String = TableLayout.plan(table, output, work, options).toJson()
}
