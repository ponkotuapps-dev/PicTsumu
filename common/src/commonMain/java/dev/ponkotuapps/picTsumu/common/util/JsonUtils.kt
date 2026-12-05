package dev.ponkotuapps.picTsumu.common.util

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

inline fun <reified T> T.encodeJson(): String =
    Json.encodeToString(this)

inline fun <reified T> String.decodeJson(): T =
    Json.decodeFromString<T>(this)

/**
 * reified ではなく、シリアライザを明示的に受け取りJSONエンコード
 */
fun <T> T.encodeJson(serializer: KSerializer<T>): String =
    Json.encodeToString(serializer, this)

/**
 * reified ではなく、シリアライザを明示的に受け取りJSONデコード
 */
fun <T> String.decodeJson(serializer: KSerializer<T>): T =
    Json.decodeFromString(serializer, this)

// ------------------------------------------------
// JsonObject getter shorthands

/**
 * JsonObject 中の key に該当する値が null(ない) or JsonNull(null値) なら真
 */
fun JsonObject.isNull(key: String) = when (get(key)) {
    null, is JsonNull -> true
    else -> false
}
fun JsonObject.jsonObject(key: String) = get(key)?.jsonObject
fun JsonObject.jsonArray(key: String) = get(key)?.jsonArray

// nullable primitive getters
// Note: string(key) の型チェックは雑。true,false,number でも値を返す
fun JsonObject.string(key: String) = get(key)?.jsonPrimitive?.contentOrNull
fun JsonObject.boolean(key: String) = string(key)?.toBooleanStrictOrNull()
fun JsonObject.int(key: String) = string(key)?.toIntOrNull()
fun JsonObject.long(key: String) = string(key)?.toLongOrNull()
fun JsonObject.float(key: String) = string(key)?.toFloatOrNull()
fun JsonObject.double(key: String) = string(key)?.toDoubleOrNull()
