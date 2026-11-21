package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.util.koin

/**
 * androidのLogcatやPCのコンソールへの出力のDI抽象化
 * - Note: Timberと異なり呼び出しクラスの自動探索などは行わない
 * - Usage:
 *      ファイル先頭に private val log = LogTag("カテゴリ名") など定義しておき
 *      出力したい箇所でlog.i("hello") のように呼び出す
 */
class LogTag(
    val category: String,
) {

    companion object {
        /**
         * android のLog API のtagに使われる。
         * アプリ側で随時変更できる
         */
        var tag = "LogTag"

        /** フォールバック、何もしないPrinter */
        val fallbackPrinter = object : Printer {
            override fun log(
                tag: String,
                category: String,
                lv: LogLv,
                ex: Throwable?,
                message: String?,
            ) = Unit
        }

        /**
         * 例外計測位置で使われるクラス名のprefixの集合
         */
        val excludeClasses = listOf(
            // LogTag自身
            LogTag::class.java.name,
        )
    }

    /** 出力先に渡すログの重要度。 */
    enum class LogLv {
        Error,
        Warn,
        Info,
        Debug,
        Verbose,
    }

    /**
     * 実際に出力する処理のDI抽象化
     */
    interface Printer {
        /**
         *  - time, tag, category, level, message (ex) を出力する
         *  - tag アプリ固有のタグ
         *  - category LogTagインスタンス固有のタグ
         *  - level e,w,i,d,v のログレベル
         *  - message メッセージ(例外がある場合は省略可能)
         *  - ex 例外メッセージとスタックトレース
         */
        fun log(
            tag: String,
            category: String,
            lv: LogLv,
            ex: Throwable? = null,
            message: String? = null,
        )
    }

    /** DI抽象化されたprinter */
    private val printer: Printer
        get() = try {
            koin.get()
        } catch (_: Throwable) {
            fallbackPrinter
        }

    /** 例外と任意のメッセージをエラーレベルで出力する。出力側の例外は結果として返す。 */
    fun e(ex: Throwable, message: String? = null) = runCatching {
        printer.log(
            tag = tag,
            category = category,
            lv = LogLv.Error,
            message = message,
            ex = ex.appendRecorderStack(excludeClasses),
        )
    }

    /** 例外と任意のメッセージを警告レベルで出力する。出力側の例外は結果として返す。 */
    fun w(ex: Throwable, message: String? = null) = runCatching {
        printer.log(
            tag = tag,
            category = category,
            lv = LogLv.Warn,
            message = message,
            ex = ex.appendRecorderStack(excludeClasses),
        )
    }

    /** メッセージをエラーレベルで出力する。出力側の例外は結果として返す。 */
    fun e(message: String) = runCatching {
        printer.log(tag = tag, category = category, lv = LogLv.Error, message = message)
    }

    /** メッセージを警告レベルで出力する。出力側の例外は結果として返す。 */
    fun w(message: String) = runCatching {
        printer.log(tag = tag, category = category, lv = LogLv.Warn, message = message)
    }

    /** メッセージを情報レベルで出力する。出力側の例外は結果として返す。 */
    fun i(message: String) = runCatching {
        printer.log(tag = tag, category = category, lv = LogLv.Info, message = message)
    }

    /** メッセージをデバッグレベルで出力する。出力側の例外は結果として返す。 */
    fun d(message: String) = runCatching {
        printer.log(tag = tag, category = category, lv = LogLv.Debug, message = message)
    }

    /** メッセージを詳細レベルで出力する。出力側の例外は結果として返す。 */
    fun v(message: String) = runCatching {
        printer.log(tag = tag, category = category, lv = LogLv.Verbose, message = message)
    }
}
