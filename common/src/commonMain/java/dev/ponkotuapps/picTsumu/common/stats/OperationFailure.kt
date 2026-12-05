package dev.ponkotuapps.picTsumu.common.stats

private val log = LogTag("OperationFailure")

/** 画面に表示する操作失敗の例外をログと例外計測に送る。 */
fun reportFailure(failure: Throwable) {
    log.e(failure)
    runCatching { telemetry.e(failure) }
}
