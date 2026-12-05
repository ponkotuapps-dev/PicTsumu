package dev.ponkotuapps.picTsumu.common.stats

/** 元の発生箇所と記録箇所の境界を示す、実在しないフレーム。 */
private val recorderStackSeparator = StackTraceElement(
    /* declaringClass = */
    "===",
    /* methodName = */
    "(below is the recorder's stack trace)",
    /* fileName = */
    "===",
    /* lineNumber = */
    -1,
)

/**
 * 元のスタックと記録箇所を結合する。以前追加した記録箇所は新しいものに置き換える。
 *
 * @param original 元の例外のスタック。
 * @param recorder 記録箇所のスタック。
 * @param excludes 記録箇所のスタックから除外するクラス名のプレフィックス。
 * @return 結合したスタック。生成できなければ null。
 */
fun mergeStackTrace(
    original: Array<StackTraceElement>,
    recorder: Array<StackTraceElement>,
    excludes: List<String> = emptyList(),
): Array<StackTraceElement>? = try {
    val prefixes = excludes.map { it.trim() }.filter { it.isNotEmpty() }
    buildList {
        addAll(original.takeWhile { it != recorderStackSeparator })
        add(recorderStackSeparator)
        addAll(
            recorder.filter { element ->
                val fqcn = element.className
                prefixes.none { fqcn.startsWith(it) }
            },
        )
    }.toTypedArray()
} catch (_: Throwable) {
    null
}

/**
 * スタックを置き換えた例外を返す。設定で例外が発生した場合は元の例外を cause として包む。
 * 設定が無視された場合は元の例外をそのまま返す。
 * 空または null のスタック、あるいはラッパーも作成できない場合は元の例外を返す。
 *
 * @param newStackTrace 設定するスタック。
 * @return 元の例外、または設定できなかった場合のラッパー例外。
 */
fun Throwable.replaceStackTrace(newStackTrace: Array<StackTraceElement>?): Throwable {
    if (newStackTrace.isNullOrEmpty()) return this
    try {
        stackTrace = newStackTrace
        return this
    } catch (_: Throwable) {
        // 変更できない例外は下のラッパーを試す。
    }
    return try {
        RuntimeException("(original: ${this::class.qualifiedName}) $message", this).apply {
            stackTrace = newStackTrace
        }
    } catch (_: Throwable) {
        this
    }
}

/**
 * 例外に記録箇所のスタックを追加する。付与できないときも元の例外を返す。
 *
 * @param excludes 記録箇所のスタックから除外するクラス名のプレフィックスのリスト
 * @return 元の例外、またはスタックを書き換えられない場合のラッパー例外。
 */
fun Throwable.appendRecorderStack(
    excludes: List<String> = emptyList(),
): Throwable = try {
    replaceStackTrace(
        newStackTrace = mergeStackTrace(
            original = stackTrace,
            recorder = RuntimeException("Exception recording location").stackTrace,
            excludes = excludes,
        ),
    )
} catch (_: Throwable) {
    this
}
