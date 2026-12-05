package dev.ponkotuapps.picTsumu.common.repository

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.decodeSavedProject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** 両プラットフォームで共通の保存形式と読込み上限を保証する。 */
object ProjectDocument {
    private const val MAX_PROJECT_BYTES = 1024 * 1024
    private const val READ_BUFFER_BYTES = 8192

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(table: ProjectTable): ByteArray {
        table.validate()
        val bytes = buildJsonObject {
            put("version", 1)
            put("table", json.encodeToJsonElement(ProjectTable.serializer(), table))
        }.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_PROJECT_BYTES) { "project exceeds size limit" }
        return bytes
    }

    /** The caller owns the stream; invalid UTF-8 and unknown document versions are rejected. */
    fun decode(input: InputStream, migrate: (JsonObject) -> JsonObject = { it }): ProjectTable {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_BYTES)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            checkIo(count != 0) { "Project read made no progress" }
            checkIo(bytes.size() <= MAX_PROJECT_BYTES - count) { "Project exceeds size limit" }
            bytes.write(buffer, 0, count)
        }
        return decodeSavedProject("Invalid saved project") {
            val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
            val root = json.parseToJsonElement(text).jsonObject
            require(root.getValue("version").jsonPrimitive.int == 1)
            json.decodeFromJsonElement(ProjectTable.serializer(), migrate(root.getValue("table").jsonObject))
                .also { it.validate() }
        }
    }
}
