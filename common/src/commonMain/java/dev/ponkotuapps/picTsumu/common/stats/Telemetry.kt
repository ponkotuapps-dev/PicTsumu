package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.serialization.json.JsonObject

/** イベントと例外のサーバ計測を提供する DI 抽象。実装側で送信設定を反映する。 */
interface Telemetry : AutoCloseable {
    /** 例外を計測する。キャンセル例外や IO 例外は計測しない。 */
    fun e(ex: Throwable)

    /** 名前付きイベントとそのプロパティを記録する。 */
    fun log(
        event: String,
        properties: JsonObject? = null,
    )

    fun saveUncaught(ex: Throwable)
}

/** DI 供給がない場合のダミー実装。 */
private object TelemetryMock : Telemetry {
    override fun close() = Unit
    override fun e(ex: Throwable) = Unit
    override fun log(event: String, properties: JsonObject?) = Unit
    override fun saveUncaught(ex: Throwable) =Unit
}

val telemetry: Telemetry
    get() = try {
        koin.get()
    } catch (_: Throwable) {
        TelemetryMock
    }

