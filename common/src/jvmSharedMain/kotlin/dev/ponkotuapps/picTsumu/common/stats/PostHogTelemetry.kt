package dev.ponkotuapps.picTsumu.common.stats

import kotlinx.serialization.json.JsonObject
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Telemetry の DI実装
 */
class PostHogTelemetry(
    val sender: PostHogSender,
    val queue: PostHogEventQueue,
    val optOut: () -> Boolean,
) : Telemetry {

    override fun saveUncaught(ex: Throwable) {
        if (!optOut()) queue.saveUncaught(ex)
    }

    override fun close() {
        // パイプライン入口のクローズ
        queue.close()
        // その後送信完了まで待機したいなら、
        // sender.senderJob をjoinするべき
    }

    override fun e(ex: Throwable) {
        when {
            optOut() -> Unit
            ex is CancellationException -> Unit
            ex is IOException -> Unit
            else -> queue.ex(ex)
        }
    }

    override fun log(
        event: String,
        properties: JsonObject?,
    ) {
        when {
            optOut() -> Unit
            else -> queue.log(
                event,
                properties,
            )
        }
    }
}
