@file:OptIn(DelicateCoroutinesApi::class)

package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.util.EmptyScope
import dev.ponkotuapps.picTsumu.common.util.decodeJson
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CancellationException
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val MAX_REQUEST_JSON_BYTES = 1024 * 1024 - 2048
private const val DEFAULT_LAZY_THRESHOLD = 10

data class PostHogSenderParams(
    // API呼び出し間の時間間隔の最低値
    val apiCallInterval: Duration = 2.seconds,
    // DBキューから一度に読む数の上限。読んだ後にJSONデータバイト数で制限される
    // lazyThreshold より大きいこと
    val maxQueueFetch: Int = 100,
    // １回の API リクエストに入れるイベントJSONデータのバイト数の上限
    // オーバーヘッドを含めてPostHogの1MB制限に収まるようにしたい
    val maxJsonBytesPerRequest: Int = MAX_REQUEST_JSON_BYTES,
    // 前回キューがカラになった時刻からlazyDuration以内かつキュー件数がlazyThreshold以内なら送信をサボる
    val lazyDuration: Duration = 30.seconds,
    val lazyThreshold: Int = min(DEFAULT_LAZY_THRESHOLD, maxQueueFetch - 1),
    //
    val dump: Boolean = false,
)

interface PostHogSender {
    val notifyChannel: Channel<Unit>
    val senderJob: Job
}

/**
 * Room の送信待ちイベントを制限付きで送信する。
 * - Android は送信許可を監視する PostHogSenderAndroid 経由で使用する。
 */
class PostHogSenderJvm(
    val params: PostHogSenderParams = PostHogSenderParams(),
    val api: PostHogApi = koin.get(),
    val dao: TelemetryEventDao = koin.get(),
    // 単体テスト時はタイムソースを変更したい
    val now: () -> Instant = { Clock.System.now() },
    val awaitSend: suspend () -> Unit = {},
) : PostHogSender {
    companion object {
        private val log = LogTag("PostHogQueueSenderJvm")
    }

    // notifyChannelがイベントを受け取ると+1される
    private val notifyFlow = MutableStateFlow(0)

    // PostHogEventQueue に渡すチャネル
    override val notifyChannel = Channel<Unit>(Channel.CONFLATED)

    override val senderJob = EmptyScope.launch(dispatcherProvider.io) {
        try {
            require(params.lazyThreshold in 0 until params.maxQueueFetch) {
                "lazyThreshold must be non-negative and smaller than maxQueueFetch"
            }
            var lastEmptyTime: Instant = Instant.DISTANT_PAST
            var lastNotifyValue = 0
            while (true) {
                // バックグラウンドでは DB にアクセスせず、送信可能になるまで待つ。
                awaitSend()
                // 古すぎるイベントを消す
                // (件数Floodの対策はPostHogEventQueueで別途行う)
                dao.deleteBefore((now() - 7.days).toEpochMilliseconds())
                // 古い方から一定件数読む
                var rows = dao.oldest(params.maxQueueFetch)
                // カラなら待機するが、notifyFlowの値が更新されたら起きる
                val deferred = if (rows.isEmpty()) {
                    if (notifyChannel.isClosedForReceive) return@launch
                    lastEmptyTime = now()
                    lastNotifyValue = notifyFlow.first { it != lastNotifyValue }
                    true
                } else if (rows.size <= params.lazyThreshold && !notifyChannel.isClosedForReceive) {
                    val remain = lastEmptyTime + params.lazyDuration - now()
                    // lazyThreshold, lazyDuration にマッチするならサボる。
                    // ただしnotifyされたら再計算からやりなおし
                    if (remain.isPositive()) {
                        try {
                            withTimeout(remain) {
                                lastNotifyValue = notifyFlow.first { it != lastNotifyValue }
                            }
                        } catch (_: TimeoutCancellationException) {
                        }
                    }
                    remain.isPositive()
                } else {
                    false
                }
                if (deferred) continue

                // 送ることは決まったが、何件送れるか?
                // DBから読んだデータのJSON部分のバイト数を数える
                var bytesSum = 0
                var n = 0
                while (n < rows.size) {
                    val newSum = bytesSum + rows[n].json.size
                    if (newSum > params.maxJsonBytesPerRequest) break
                    ++n
                    bytesSum = newSum
                }
                // リクエストサイズ制限に収まる数にフィルタする。
                // ただし0だと状況が改善しないので最低でも1件は送りたい
                rows = rows.take(n.coerceAtLeast(1))

                val deleteUuids = mutableSetOf<String>()
                var wasApiCalled = false
                try {
                    val events = rows.mapNotNull { row ->
                        try {
                            row.json.decodeToString()
                                .also { if (params.dump) log.i("sending $it") }
                                .decodeJson<PostHogEvent>()
                        } catch (ex: IllegalArgumentException) {
                            log.w(ex, "Discarding malformed telemetry event")
                            deleteUuids.add(row.uuid)
                            null
                        }
                    }
                    if (events.isNotEmpty()) {
                        wasApiCalled = true
                        deleteUuids.addAll(api.capture(events = events))
                    }
                } finally {
                    dao.deleteByUuid(deleteUuids)
                }
                if (wasApiCalled) delay(params.apiCallInterval)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
            // Isolate telemetry worker failures from application operations.
            log.e(ex, "Telemetry transmitter failed")
        }
    }

    init {
        // notifyChannel を読むジョブ
        EmptyScope.launch(dispatcherProvider.io) {
            try {
                for (@Suppress("unused") unused in notifyChannel) {
                    notifyFlow.update { it + 1 }
                }
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // Always wake the sender if the notification reader terminates abnormally.
                log.e(ex, "notifyChannelReader failed.")
            } finally {
                // notifyChannel が閉じても例外つきでも notifyFlow を更新する
                notifyFlow.update { it + 1 }
            }
        }
    }
}
