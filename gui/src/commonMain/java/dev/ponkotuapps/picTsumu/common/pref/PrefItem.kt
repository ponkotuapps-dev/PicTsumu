package dev.ponkotuapps.picTsumu.common.pref

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import dev.ponkotuapps.picTsumu.common.util.decodeJson
import dev.ponkotuapps.picTsumu.common.util.encodeJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import org.jetbrains.compose.resources.StringResource
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.enums.EnumEntries
import kotlin.enums.enumEntries

/** 文字列ストア上の値と設定画面に表示する情報を結び付ける設定項目。 */
abstract class PrefItem<T> {
    /** 設定値を保持するPrefStore */
    abstract val store: PrefStore

    /** ストア上のキー名 */
    abstract val key: String

    /** デフォルト値。Storeに値がない(null)の際に補われる。 */
    abstract val defaultValue: T

    /** 設定UIに表示されるタイトル */
    abstract val titleId: StringResource

    /** 設定UIに表示される説明文 */
    abstract val descId: StringResource?

    /** 設定値の取得 */
    val value: T
        get() = decode(store.all().value[key]) ?: defaultValue

    /** 設定値の監視 */
    val flow: Flow<T>
        get() = store.get(key)
            .map { decode(store.all().value[key]) ?: defaultValue }
            .distinctUntilChanged()

    @Composable
    fun state(
        context: CoroutineContext = EmptyCoroutineContext,
    ) = flow.collectAsState(
        initial = value,
        context = context,
    )

    /** 設定値を文字列にエンコード */
    abstract fun encode(src: T): String?

    /** 設定値を文字列から復元 */
    abstract fun decode(src: String?): T?

    /** 設定値の取得ショートハンド */
    operator fun invoke() = value

    /** 設定値の更新 */
    fun set(value: T) = store.update { set(key, encode(value)) }
}

// =============================================
// Non-null PrefItem implements

/**
 * 文字列を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemString(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: String,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<String>() {
    override fun encode(src: String) = src
    override fun decode(src: String?) = src ?: defaultValue
}

/**
 * 真偽値を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemBoolean(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Boolean,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Boolean>() {
    override fun encode(src: Boolean) = src.toString()
    override fun decode(src: String?) = src?.toBoolean() ?: defaultValue
}

/**
 * Int 整数を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemInt(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Int,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Int>() {
    override fun encode(src: Int) = src.toString()
    override fun decode(src: String?) = src?.toIntOrNull() ?: defaultValue
}

/**
 * Long 整数を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemLong(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Long,
    override val titleId: StringResource,
    override val descId: StringResource?,
    private val range: LongRange? = null,
) : PrefItem<Long>() {
    override fun encode(src: Long): String {
        require(range == null || src in range) { "Preference $key is outside its valid range" }
        return src.toString()
    }

    override fun decode(src: String?): Long {
        val value = src?.toLongOrNull() ?: defaultValue
        val bounds = range ?: return value
        // 旧バージョンで許容されていた上限超過値は有効最大値として復元する。
        return if (value < bounds.first) defaultValue else value.coerceAtMost(bounds.last)
    }
}

/**
 * Float 数値を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemFloat(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Float,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Float>() {
    override fun encode(src: Float) = src.toString()
    override fun decode(src: String?) = src?.toFloatOrNull() ?: defaultValue
}

/**
 * Double 数値を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemDouble(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Double,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Double>() {
    override fun encode(src: Double) = src.toString()
    override fun decode(src: String?) = src?.toDoubleOrNull() ?: defaultValue
}

/** enum の名前を保存する。未設定や不明な名前は既定値として扱う。 */
/**
 * 列挙値を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemEnum<T : Enum<T>>(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: T,
    override val titleId: StringResource,
    override val descId: StringResource?,
    private val values: EnumEntries<T>,
) : PrefItem<T>() {
    override fun encode(src: T) = src.name
    override fun decode(src: String?) = values.firstOrNull { it.name == src } ?: defaultValue
}

/**
 * JSON で表現する値を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemJson<T : Any>(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: T,
    override val titleId: StringResource,
    override val descId: StringResource?,
    private val serializer: KSerializer<T>,
) : PrefItem<T>() {
    override fun encode(src: T) = src.encodeJson(serializer)
    override fun decode(src: String?) = src?.decodeJson(serializer) ?: defaultValue
}

// =============================================
// Nullable PrefItem implements

/**
 * 文字列（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableString(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: String?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<String?>() {
    override fun encode(src: String?) = src
    override fun decode(src: String?) = src ?: defaultValue
}

/**
 * 真偽値（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableBoolean(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Boolean?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Boolean?>() {
    override fun encode(src: Boolean?) = src?.toString()
    override fun decode(src: String?) = src?.toBoolean() ?: defaultValue
}

/**
 * Int 整数（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableInt(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Int?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Int?>() {
    override fun encode(src: Int?) = src?.toString()
    override fun decode(src: String?) = src?.toIntOrNull() ?: defaultValue
}

/**
 * Long 整数（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableLong(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Long?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Long?>() {
    override fun encode(src: Long?) = src?.toString()
    override fun decode(src: String?) = src?.toLongOrNull() ?: defaultValue
}

/**
 * Float 数値（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableFloat(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Float?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Float?>() {
    override fun encode(src: Float?) = src?.toString()
    override fun decode(src: String?) = src?.toFloatOrNull() ?: defaultValue
}

/**
 * Double 数値（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableDouble(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: Double?,
    override val titleId: StringResource,
    override val descId: StringResource?,
) : PrefItem<Double?>() {
    override fun encode(src: Double?) = src?.toString()
    override fun decode(src: String?) = src?.toDoubleOrNull() ?: defaultValue
}

/**
 * 列挙値（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableEnum<T : Enum<T>>(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: T?,
    override val titleId: StringResource,
    override val descId: StringResource?,
    private val values: EnumEntries<T>,
) : PrefItem<T?>() {
    /** Note: encode結果がnullならPrefStoreからキーが削除される */
    override fun encode(src: T?) = src?.name
    override fun decode(src: String?) = values.firstOrNull { it.name == src } ?: defaultValue
}

/**
 * JSON で表現する値（null を許容）を文字列ストアに保存する設定項目。
 *
 * @property store 設定値の保存先。
 * @property key ストア内のキー。
 * @property defaultValue 保存値を復元できない場合の既定値。
 * @property titleId 設定画面に表示する項目名。
 * @property descId 設定画面に表示する説明。
 */
class PrefItemNullableJson<T>(
    override val store: PrefStore,
    override val key: String,
    override val defaultValue: T?,
    override val titleId: StringResource,
    override val descId: StringResource?,
    private val serializer: KSerializer<T>,
) : PrefItem<T?>() {
    override fun encode(src: T?) = src?.encodeJson(serializer)
    override fun decode(src: String?) = src?.decodeJson(serializer) ?: defaultValue
}

// ============================================
// shorthands

fun PrefStore.stringPref(
    key: String,
    defaultValue: String = "",
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemString(this, key, defaultValue, titleId, descId)

fun PrefStore.nullableStringPref(
    key: String,
    defaultValue: String? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableString(this, key, defaultValue, titleId, descId)

fun PrefStore.booleanPref(
    key: String,
    defaultValue: Boolean = false,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemBoolean(this, key, defaultValue, titleId, descId)

fun PrefStore.nullableBooleanPref(
    key: String,
    defaultValue: Boolean? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableBoolean(this, key, defaultValue, titleId, descId)

fun PrefStore.intPref(
    key: String,
    defaultValue: Int = 0,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemInt(this, key, defaultValue, titleId, descId)

fun PrefStore.nullableIntPref(
    key: String,
    defaultValue: Int? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableInt(this, key, defaultValue, titleId, descId)

fun PrefStore.longPref(
    key: String,
    defaultValue: Long = 0L,
    titleId: StringResource,
    descId: StringResource? = null,
    range: LongRange? = null,
) = PrefItemLong(this, key, defaultValue, titleId, descId, range)

fun PrefStore.nullableLongPref(
    key: String,
    defaultValue: Long? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableLong(this, key, defaultValue, titleId, descId)

fun PrefStore.floatPref(
    key: String,
    defaultValue: Float = 0f,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemFloat(this, key, defaultValue, titleId, descId)

fun PrefStore.nullableFloatPref(
    key: String,
    defaultValue: Float? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableFloat(this, key, defaultValue, titleId, descId)

fun PrefStore.doublePref(
    key: String,
    defaultValue: Double = 0.0,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemDouble(this, key, defaultValue, titleId, descId)

fun PrefStore.nullableDoublePref(
    key: String,
    defaultValue: Double? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableDouble(this, key, defaultValue, titleId, descId)

inline fun <reified T : Enum<T>> PrefStore.enumPref(
    key: String,
    defaultValue: T,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemEnum(
    store = this,
    key = key,
    defaultValue = defaultValue,
    titleId = titleId,
    descId = descId,
    values = enumEntries<T>(),
)

inline fun <reified T : Enum<T>> PrefStore.nullableEnumPref(
    key: String,
    defaultValue: T? = null,
    titleId: StringResource,
    descId: StringResource? = null,
) = PrefItemNullableEnum(
    store = this,
    key = key,
    defaultValue = defaultValue,
    titleId = titleId,
    descId = descId,
    values = enumEntries<T>(),
)

inline fun <reified T : Any> PrefStore.jsonPref(
    key: String,
    defaultValue: T,
    titleId: StringResource,
    descId: StringResource? = null,
    serializer: KSerializer<T> = serializer<T>(),
) = PrefItemJson(
    store = this,
    key = key,
    defaultValue = defaultValue,
    titleId = titleId,
    descId = descId,
    serializer = serializer,
)

inline fun <reified T : Any> PrefStore.nullableJsonPref(
    key: String,
    defaultValue: T,
    titleId: StringResource,
    descId: StringResource? = null,
    serializer: KSerializer<T> = serializer<T>(),
) = PrefItemNullableJson(
    store = this,
    key = key,
    defaultValue = defaultValue,
    titleId = titleId,
    descId = descId,
    serializer = serializer,
)
