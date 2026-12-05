package dev.ponkotuapps.picTsumu.appAndroid

import android.util.AtomicFile
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.repository.ProjectDocument
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

private const val MAX_IMAGE_ID_LENGTH = 128

/** One app-private project; callers must serialize use across store instances. */
internal class AndroidProjectStore(file: File) {
    private val atomic = AtomicFile(file)

    @Synchronized fun save(table: ProjectTable) {
        val document = ProjectDocument.encode(table)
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
        return atomic.openRead().use { input -> ProjectDocument.decode(input) { migrateLegacyIds(it, base) } }
    }

    private fun migrateLegacyIds(table: JsonObject, base: File): JsonObject {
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
        return JsonObject(table + ("cells" to JsonArray(cells)))
    }
}
