package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.util.encodeJson
import dev.ponkotuapps.picTsumu.common.util.string
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.coroutines.executeAsync
import okio.BufferedSink
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CancellationException
import kotlin.math.min
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

private const val HTTP_OK = 200
private const val MILLIS_PER_SECOND = 1000L

/** PostHog Capture v1 API へのアクセスとリトライを扱う */
class PostHogApi(
    okHttpClient: OkHttpClient,
    private val projectToken: String = projectTokenDefault,
    private val apiPrefix: String = apiHostDefault,
) {
    companion object {
        private val log = LogTag("PostHogApi")
        private const val apiHostDefault = "https://eu.i.posthog.com"
        private const val projectTokenDefault = "phc_uVQXWimPNDxjB4apGv5kMHG7aACL3aSkE46MQTB7qrC2"
        private val mediaTypeJson = "application/json".toMediaType()
        private const val MAX_ATTEMPTS = 4
        private const val BASE_DELAY_MS = 500L
        private const val MAX_DELAY_MS = 30_000L
        private val retryableHttpStatuses = setOf(404, 408, 429, 500, 502, 503, 504)
    }

    /**
     * PostHogのAPIはリトライ挙動のカスタマイズを要求するので、
     * okHttpClient のデフォルト挙動を少し変える
     */
    private val client = okHttpClient.newBuilder()
        .retryOnConnectionFailure(false)
        .build()

    /**
     * Capture v1 の送信と回数を限定した再試行。
     * 送信成功・拒否・再試行上限到達により、再試行不要になったイベントの UUID を返す。
     */
    suspend fun capture(
        events: List<PostHogEvent>,
        // When you built this batch, in RFC 3339 format.
        // like as "2026-10-19T12:00:00.250Z"
        createdAt: String = Instant.now().toString(),
        // true to send the batch as a historical migration.
        // It applies to every event in the request,
        // so send historical and live events in separate requests.
        historicalMigration: Boolean? = null,
    ): Set<String> {
        if (events.isEmpty()) return emptySet()
        val requestId = UUID.randomUUID().toString()
        var pending = events
        val completed = mutableSetOf<String>()
        var delayMs = BASE_DELAY_MS
        for (attempt in 1..MAX_ATTEMPTS) {
            var retryAfterMs: Long? = null
            try {
                val body = PostHogCaptureForm(
                    batch = pending,
                    createdAt = createdAt,
                    historicalMigration = historicalMigration,
                ).encodeJson().toRequestBody(mediaTypeJson)
                val request = Request.Builder()
                    .url("$apiPrefix/i/v1/analytics/events")
                    .header("Authorization", "Bearer $projectToken")
                    .header("User-Agent", "PicTsumu/1")
                    .header("PostHog-Sdk-Info", "pictsumu/1")
                    .header("PostHog-Request-Timestamp", Instant.now().toString())
                    .header("PostHog-Request-Id", requestId)
                    .header("PostHog-Attempt", attempt.toString())
                    .post(
                        object : RequestBody() {
                            override fun contentType() = body.contentType()
                            override fun contentLength() = body.contentLength()
                            override fun isOneShot() = true
                            override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
                        },
                    )
                    .build()
                client.newCall(request).executeAsync().use { response ->
                    val finished = when (response.code) {
                        HTTP_OK -> {
                            // 項目ごとのリトライ指定があれば読むが、
                            // レスポンスボディが期待と異なるなら「リトライしない」方に寄せる。
                            // サーバ側不備での無限リトライを避けるためだ
                            val results = runCatching {
                                Json.parseToJsonElement(response.body.string()).jsonObject["results"]?.jsonObject
                            }.getOrNull() ?: JsonObject(emptyMap())
                            val retryRequired = pending.filter { event ->
                                val resultObj = results[event.uuid]?.jsonObject
                                val resultCode = resultObj?.string("result")
                                val details = resultObj?.string("details")
                                if (!details.isNullOrEmpty()) {
                                    // detailsのコンソールログ出力は品質改善に役立つかもしれない
                                    log.w("Per-event results: ${event.uuid} $resultCode, $details")
                                }
                                // null はリトライしない
                                resultCode == "retry"
                            }
                            pending.filter { !retryRequired.contains(it) }.forEach {
                                completed.add(it.uuid)
                            }
                            pending = retryRequired
                            retryRequired.isEmpty()
                        }

                        in retryableHttpStatuses -> {
                            log.w("retryable HTTP ${response.code}")
                            false
                        }

                        else -> {
                            log.w("rejected by HTTP ${response.code}")
                            completed.addAll(pending.map { it.uuid })
                            true
                        }
                    }
                    if (finished) return completed
                    retryAfterMs = response.header("Retry-After")?.toLongOrNull()
                        ?.coerceIn(0L, Long.MAX_VALUE / MILLIS_PER_SECOND)?.times(MILLIS_PER_SECOND)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
                // HTTP transport and response/interceptor failures share the existing bounded retry policy.
                log.w("PostHog send failed: ${ex.javaClass.simpleName}")
            }
            if (attempt < MAX_ATTEMPTS) {
                delay((retryAfterMs ?: (delayMs + Random.nextLong(0, delayMs / 2))).milliseconds)
                delayMs = min(delayMs * 2, MAX_DELAY_MS)
            }
        }
        log.w("PostHog retry limit reached; dropping ${pending.size} events")
        completed.addAll(pending.map { it.uuid })
        return completed
    }
}
