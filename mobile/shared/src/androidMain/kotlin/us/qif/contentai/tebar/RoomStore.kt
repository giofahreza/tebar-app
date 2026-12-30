package us.qif.contentai.tebar

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import us.qif.contentai.tebar.data.AccountRow
import us.qif.contentai.tebar.data.CommentRow
import us.qif.contentai.tebar.data.ItemRow
import us.qif.contentai.tebar.data.LocalStore
import us.qif.contentai.tebar.data.PostRow

@Entity(tableName = "account")
internal data class AccountEntity(@PrimaryKey val id: String, val json: String)

@Entity(tableName = "post")
internal data class PostEntity(
    @PrimaryKey val id: String,
    val json: String,
    val status: String,
    val effectiveAt: Long,
    val fetchedAt: Long,
)

@Entity(tableName = "comment")
internal data class CommentEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val json: String,
    val replyStatus: String,
    val commentedAt: Long,
    val fetchedAt: Long,
)

@Entity(tableName = "meta")
internal data class MetaEntity(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "item", primaryKeys = ["kind", "id"])
internal data class ItemEntity(
    val kind: String,
    val id: String,
    val json: String,
    val sort: Long,
    val accountId: String?,
    val fetchedAt: Long,
)

@Dao
internal interface CacheDao {
    @Query("SELECT * FROM item WHERE kind = :kind") fun items(kind: String): Flow<List<ItemEntity>>
    @Query("SELECT * FROM item WHERE kind = :kind") suspend fun itemSnapshot(kind: String): List<ItemEntity>
    @Query("SELECT * FROM item") suspend fun allItems(): List<ItemEntity>
    @Upsert suspend fun upsertItems(rows: List<ItemEntity>)
    @Query("DELETE FROM item WHERE kind = :kind AND id IN (:ids)") suspend fun deleteItems(kind: String, ids: List<String>)
    @Query("DELETE FROM item") suspend fun clearItems()

    @Query("SELECT * FROM account") fun accounts(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM post") fun posts(): Flow<List<PostEntity>>
    @Query("SELECT * FROM comment") fun comments(): Flow<List<CommentEntity>>
    @Query("SELECT value FROM meta WHERE `key` = :key") fun meta(key: String): Flow<String?>

    @Query("SELECT * FROM account") suspend fun accountSnapshot(): List<AccountEntity>
    @Query("SELECT * FROM post") suspend fun postSnapshot(): List<PostEntity>
    @Query("SELECT * FROM comment") suspend fun commentSnapshot(): List<CommentEntity>
    @Query("SELECT value FROM meta WHERE `key` = :key") suspend fun getMeta(key: String): String?

    @Upsert suspend fun upsertAccounts(rows: List<AccountEntity>)
    @Upsert suspend fun upsertPosts(rows: List<PostEntity>)
    @Upsert suspend fun upsertComments(rows: List<CommentEntity>)
    @Upsert suspend fun putMeta(row: MetaEntity)

    @Query("DELETE FROM account") suspend fun clearAccounts()
    @Query("DELETE FROM post") suspend fun clearPosts()
    @Query("DELETE FROM comment") suspend fun clearComments()
    @Query("DELETE FROM meta") suspend fun clearMeta()
    @Query("DELETE FROM meta WHERE `key` LIKE 'sync:%' OR `key` LIKE 'count:%'") suspend fun clearSyncMeta()
    @Query("DELETE FROM meta WHERE `key` = :key") suspend fun deleteMeta(key: String)
    @Query("DELETE FROM post WHERE id IN (:ids)") suspend fun deletePosts(ids: List<String>)
    @Query("DELETE FROM comment WHERE id IN (:ids)") suspend fun deleteComments(ids: List<String>)

    @Transaction
    suspend fun replaceAccounts(rows: List<AccountEntity>) {
        clearAccounts()
        upsertAccounts(rows)
    }

    @Transaction
    suspend fun clear(everything: Boolean) {
        clearAccounts()
        clearPosts()
        clearComments()
        clearItems()
        if (everything) clearMeta() else clearSyncMeta()
    }
}

@Database(
    entities = [AccountEntity::class, PostEntity::class, CommentEntity::class, MetaEntity::class, ItemEntity::class],
    version = 2,
    exportSchema = false,
)
internal abstract class CacheDatabase : RoomDatabase() {
    abstract fun dao(): CacheDao
}

/** Version 2 only adds a table, so the unsent post survives the update. */
private val ADD_ITEMS = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `item` (`kind` TEXT NOT NULL, `id` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                "`sort` INTEGER NOT NULL, `accountId` TEXT, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`, `id`))",
        )
    }
}

/** SQLite limits how many values one statement may bind. */
private const val DELETE_BATCH = 500

class RoomStore(context: Context) : LocalStore {
    private val dao = Room.databaseBuilder(context, CacheDatabase::class.java, "tebar-cache.db")
        // Always add a Migration with a schema change: dropping the database would lose
        // the unsent post and its idempotency key.
        .addMigrations(ADD_ITEMS)
        .build()
        .dao()

    override fun items(kind: String) = dao.items(kind).map { rows -> rows.map { it.toRow() } }.distinctUntilChanged()
    override suspend fun itemSnapshot(kind: String) = dao.itemSnapshot(kind).map { it.toRow() }
    override suspend fun allItems() = dao.allItems().map { it.toRow() }
    override suspend fun upsertItems(rows: List<ItemRow>) = dao.upsertItems(rows.map { it.toEntity() })
    override suspend fun deleteItems(kind: String, ids: List<String>) {
        ids.chunked(DELETE_BATCH).forEach { dao.deleteItems(kind, it) }
    }
    private fun ItemEntity.toRow() = ItemRow(kind, id, json, sort, accountId, fetchedAt)
    private fun ItemRow.toEntity() = ItemEntity(kind, id, json, sort, accountId, fetchedAt)

    override fun accounts() = dao.accounts().map { rows -> rows.map { AccountRow(it.id, it.json) } }.distinctUntilChanged()
    override fun posts() = dao.posts().map { rows -> rows.map { it.toRow() } }.distinctUntilChanged()
    override fun comments() = dao.comments().map { rows -> rows.map { it.toRow() } }.distinctUntilChanged()
    override fun meta(key: String) = dao.meta(key).distinctUntilChanged()

    override suspend fun accountSnapshot() = dao.accountSnapshot().map { AccountRow(it.id, it.json) }
    override suspend fun postSnapshot() = dao.postSnapshot().map { it.toRow() }
    override suspend fun commentSnapshot() = dao.commentSnapshot().map { it.toRow() }

    override suspend fun replaceAccounts(rows: List<AccountRow>) =
        dao.replaceAccounts(rows.map { AccountEntity(it.id, it.json) })

    override suspend fun upsertPosts(rows: List<PostRow>) =
        dao.upsertPosts(rows.map { PostEntity(it.id, it.json, it.status, it.effectiveAt, it.fetchedAt) })

    override suspend fun deletePosts(ids: List<String>) {
        ids.chunked(DELETE_BATCH).forEach { dao.deletePosts(it) }
    }

    override suspend fun upsertComments(rows: List<CommentRow>) = dao.upsertComments(
        rows.map { CommentEntity(it.id, it.accountId, it.json, it.replyStatus, it.commentedAt, it.fetchedAt) },
    )

    override suspend fun deleteComments(ids: List<String>) {
        ids.chunked(DELETE_BATCH).forEach { dao.deleteComments(it) }
    }

    override suspend fun getMeta(key: String) = dao.getMeta(key)

    override suspend fun setMeta(key: String, value: String?) {
        if (value == null) dao.deleteMeta(key) else dao.putMeta(MetaEntity(key, value))
    }

    override suspend fun clear(everything: Boolean) = dao.clear(everything)

    private fun PostEntity.toRow() = PostRow(id, json, status, effectiveAt, fetchedAt)
    private fun CommentEntity.toRow() = CommentRow(id, accountId, json, replyStatus, commentedAt, fetchedAt)
}
