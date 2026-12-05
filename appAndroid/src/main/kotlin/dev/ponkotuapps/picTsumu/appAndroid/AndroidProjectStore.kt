package dev.ponkotuapps.picTsumu.appAndroid

import android.util.AtomicFile
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.decodeSavedProject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

private const val MAX_PROJECT_BYTES = 1024 * 1024
private const val READ_BUFFER_BYTES = 8192
private const val MAX_IMAGE_ID_LENGTH = 128

/** One app-private project; callers must serialize use across store instances. */
internal class AndroidProjectStore(file: File) {
    private val atomic = AtomicFile(file)
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val maxBytes = MAX_PROJECT_BYTES

    @Synchronized fun save(table: ProjectTable) {
        table.validate()
        val document = buildJsonObject {
            put("version", 1)
            put("table", json.encodeToJsonElement(ProjectTable.serializer(), table))
        }.toString().toByteArray(Charsets.UTF_8)
        require(document.size <= maxBytes) { "project exceeds size limit" }
        val stream = atomic.startWrite()
        try {
            stream.write(document)
            atomic.finishWrite(stream)
        } catch (@Suppress("TooGenericExceptionCaught") error: Throwable) {
            // AtomicFile must roll back a failed write even for non-I/O failures.
            error.addCleanupFailure { atomic.failWrite(stream) }
            throw error
        }
    }

    /** Returns null only when no committed project exists; invalid data is reported. */
    @Synchronized fun load(): ProjectTable? {
        val base = atomic.baseFile
        if (!base.exists() && !File(base.path + ".bak").exists()) return null
        val bytes = atomic.openRead().use { input ->
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                checkIo(count != 0) { "Project read made no progress" }
                checkIo(result.size() <= maxBytes - count) { "Project exceeds size limit" }
                result.write(buffer, 0, count)
            }
            result.toByteArray()
        }
        return decodeSavedProject("Invalid saved project") {
            val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            val root = json.parseToJsonElement(text).jsonObject
            require(root.getValue("version").jsonPrimitive.int == 1)
            val table = root.getValue("table").jsonObject
            // Older projects stored an app-local source ID. Resolve it without changing files.
            val cells = table.getValue("cells").jsonArray.map { element ->
                val cell = element.jsonObject
                if ("sourceId" !in cell) {
                    cell
                } else {
                    require("imageFile" !in cell)
                    val old = cell.getValue("sourceId").jsonPrimitive
                    require(old.isString)
                    val id = old.content
                    require(
                        id.isNotEmpty() && id.length <= MAX_IMAGE_ID_LENGTH && id.all {
                            it in 'a'..'z' || it in '0'..'9' || it == '-' ||
                                it == '_'
                        }
                    )
                    JsonObject(
                        cell.filterKeys {
                            it != "sourceId"
                        } + ("imageFile" to JsonPrimitive(File(base.parentFile, "images/$id").absolutePath))
                    )
                }
            }
            val migrated = JsonObject(table + ("cells" to JsonArray(cells)))
            json.decodeFromJsonElement(ProjectTable.serializer(), migrated).also { it.validate() }
        }
    }
}
