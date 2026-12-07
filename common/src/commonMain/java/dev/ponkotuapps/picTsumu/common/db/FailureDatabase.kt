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
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider

/** 保存に失敗した操作の履歴。
 * @property id 自動採番される履歴 ID。
 * @property timestampMillis Unix epoch からのミリ秒。
 * @property errorDetail 失敗の詳細情報。
 */
@Entity(tableName = "save_failures")
data class SaveFailure(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val errorDetail: String,
)

/** 保存失敗履歴の登録、取得、削除を行う。 */
@Dao
interface SaveFailureDao {
    /** 失敗履歴を追加し、採番された ID を返す。 */
    @Insert
    suspend fun insert(failure: SaveFailure): Long

    /** 新しい日時、同日時なら ID の降順で履歴を取得する。 */
    @Query("SELECT * FROM save_failures ORDER BY timestampMillis DESC, id DESC")
    suspend fun list(): List<SaveFailure>

    /** 指定 ID の履歴を削除する。 */
    @Query("DELETE FROM save_failures WHERE id = :id")
    suspend fun delete(id: Long)
}

/** 保存失敗履歴の Room データベース。 */
@Database(entities = [SaveFailure::class], version = 1)
@ConstructedBy(FailureDatabaseConstructor::class)
abstract class FailureDatabase : RoomDatabase() {
    /** 保存失敗履歴を操作する DAO を返す。 */
    abstract fun failures(): SaveFailureDao
}

/** 各プラットフォームの Room 生成実装への入口。 */
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object FailureDatabaseConstructor : RoomDatabaseConstructor<FailureDatabase> {
    override fun initialize(): FailureDatabase
}

/** Bundled SQLite と注入された IO ディスパッチャーを使用してデータベースを構築する。 */
fun buildFailureDatabase(
    builder: RoomDatabase.Builder<FailureDatabase>,
    dispatchers: DispatcherProvider = dispatcherProvider,
): FailureDatabase =
    builder.setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(dispatchers.io)
        .build()
