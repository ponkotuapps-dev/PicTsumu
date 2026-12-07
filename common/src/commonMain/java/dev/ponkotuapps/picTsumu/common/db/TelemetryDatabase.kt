package dev.ponkotuapps.picTsumu.common.db

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Transaction
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import java.util.Objects

private const val DEFAULT_MAX_DATABASE_BYTES = 128L * 1024 * 1024

/** 送信前のイベント。ID はデータベースへの登録順を示す。 */
@Entity(tableName = "telemetry_events")
data class TelemetryEventRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val uuid: String,
    // UTF-8 JSON blob
    val json: ByteArray,
) {
    override fun equals(other: Any?) = when {
        other === this -> true
        other !is TelemetryEventRow -> false
        // Note: 未採番IDがあるならIDを比較しない
        else -> (id == 0L || other.id == 0L || id == other.id) &&
            timestampMillis == other.timestampMillis &&
            uuid == other.uuid &&
            json.size == other.json.size
    }

    override fun hashCode() =
        Objects.hash(timestampMillis, uuid, json.size)
}

@Dao
interface TelemetryEventDao {
    @Insert
    suspend fun insert(row: TelemetryEventRow): Long

    @Query("SELECT * FROM telemetry_events ORDER BY id ASC LIMIT :limit")
    suspend fun oldest(limit: Int): List<TelemetryEventRow>

    @Query("DELETE FROM telemetry_events WHERE id <= :lastId")
    suspend fun deleteThrough(lastId: Long)

    @Query("DELETE FROM telemetry_events WHERE timestampMillis < :cutoff")
    suspend fun deleteBefore(cutoff: Long)

    @Query("DELETE FROM telemetry_events WHERE uuid IN (:uuids)")
    suspend fun deleteByUuid(uuids: Collection<String>)

    @Query(
        "DELETE FROM telemetry_events WHERE id IN (SELECT id FROM telemetry_events ORDER BY id DESC LIMIT -1 " +
            "OFFSET :maxEvents)"
    )
    suspend fun trim(maxEvents: Int)

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(json AS BLOB))), 0) FROM telemetry_events")
    suspend fun totalBytes(): Long

    @Query("DELETE FROM telemetry_events WHERE id = (SELECT MIN(id) FROM telemetry_events)")
    suspend fun deleteOldest()

    @Transaction
    suspend fun insertBounded(
        row: TelemetryEventRow,
        cutoff: Long,
        maxEvents: Int,
        maxBytes: Long = DEFAULT_MAX_DATABASE_BYTES
    ) {
        deleteBefore(cutoff)
        insert(row)
        trim(maxEvents)
        while (totalBytes() > maxBytes) deleteOldest()
    }
}

@Database(entities = [TelemetryEventRow::class], version = 1)
@ConstructedBy(TelemetryDatabaseConstructor::class)
abstract class TelemetryDatabase : RoomDatabase() {
    abstract fun events(): TelemetryEventDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object TelemetryDatabaseConstructor : RoomDatabaseConstructor<TelemetryDatabase> {
    override fun initialize(): TelemetryDatabase
}

fun buildTelemetryDatabase(
    builder: RoomDatabase.Builder<TelemetryDatabase>,
    dispatchers: DispatcherProvider = dispatcherProvider,
): TelemetryDatabase =
    builder.setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(dispatchers.io).build()
