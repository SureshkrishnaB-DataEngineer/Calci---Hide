package io.github.sureshkrishnab.vaultshield.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultFolderDao {
    @Query("SELECT * FROM vault_folders ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<VaultFolderEntity>>

    @Query("SELECT * FROM vault_folders ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<VaultFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: VaultFolderEntity): Long

    @Update
    suspend fun update(folder: VaultFolderEntity)

    @Delete
    suspend fun delete(folder: VaultFolderEntity)
}

@Dao
interface VaultItemDao {
    @Query("SELECT * FROM vault_items WHERE trashedAtMillis IS NULL ORDER BY addedAtMillis DESC")
    fun observeActiveItems(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE trashedAtMillis IS NULL AND mediaType = :mediaType ORDER BY addedAtMillis DESC")
    fun observeActiveByType(mediaType: String): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE trashedAtMillis IS NULL AND folderId = :folderId ORDER BY addedAtMillis DESC")
    fun observeByFolder(folderId: Long): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE trashedAtMillis IS NOT NULL ORDER BY trashedAtMillis DESC")
    fun observeTrashedItems(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE trashedAtMillis IS NOT NULL AND trashedAtMillis <= :cutoffMillis")
    suspend fun getExpiredTrashedItems(cutoffMillis: Long): List<VaultItemEntity>

    @Query("SELECT * FROM vault_items")
    suspend fun getAll(): List<VaultItemEntity>

    @Query("SELECT blobFileName FROM vault_items")
    suspend fun getAllBlobFileNames(): List<String>

    @Query("SELECT thumbFileName FROM vault_items WHERE thumbFileName IS NOT NULL")
    suspend fun getAllThumbFileNames(): List<String>

    @Query("SELECT * FROM vault_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VaultItemEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: VaultItemEntity): Long

    @Query("UPDATE vault_items SET trashedAtMillis = :trashedAtMillis WHERE id = :id")
    suspend fun setTrashedAt(id: Long, trashedAtMillis: Long?)

    @Query("UPDATE vault_items SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?)

    @Query("UPDATE vault_items SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun moveItemsToFolder(ids: List<Long>, folderId: Long?)

    @Query("UPDATE vault_items SET trashedAtMillis = :trashedAtMillis WHERE id IN (:ids)")
    suspend fun trashItems(ids: List<Long>, trashedAtMillis: Long)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SecretNoteDao {
    @Query("SELECT * FROM secret_notes ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<SecretNoteEntity>>

    @Query("SELECT * FROM secret_notes ORDER BY updatedAtMillis DESC")
    suspend fun getAll(): List<SecretNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: SecretNoteEntity): Long

    @Delete
    suspend fun delete(note: SecretNoteEntity)
}

@Dao
interface LockedAppDao {
    @Query("SELECT * FROM locked_apps ORDER BY packageName ASC")
    fun observeAll(): Flow<List<LockedAppEntity>>

    @Query("SELECT packageName FROM locked_apps WHERE isLocked = 1")
    fun observeLockedPackageNames(): Flow<List<String>>

    @Query("SELECT packageName FROM locked_apps WHERE isLocked = 1")
    suspend fun getLockedPackageNames(): List<String>

    @Query("SELECT * FROM locked_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): LockedAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LockedAppEntity)

    @Query("UPDATE locked_apps SET lastUnlockedAtMillis = :timestampMillis WHERE packageName = :packageName")
    suspend fun updateLastUnlocked(packageName: String, timestampMillis: Long)

    @Query("DELETE FROM locked_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}

@Dao
interface IntruderLogDao {
    @Query("SELECT * FROM intruder_logs ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<IntruderLogEntity>>

    @Query("SELECT * FROM intruder_logs ORDER BY timestampMillis DESC")
    suspend fun getAll(): List<IntruderLogEntity>

    @Query("SELECT photoBlobName FROM intruder_logs WHERE photoBlobName IS NOT NULL")
    suspend fun getAllPhotoBlobNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: IntruderLogEntity): Long

    @Query("DELETE FROM intruder_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM intruder_logs")
    suspend fun clearAll()
}

@Dao
interface HiddenAppDao {
    @Query("SELECT * FROM hidden_apps ORDER BY displayLabel COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<HiddenAppEntity>>

    @Query("SELECT * FROM hidden_apps ORDER BY displayLabel COLLATE NOCASE ASC")
    suspend fun getAll(): List<HiddenAppEntity>

    @Query("SELECT packageName FROM hidden_apps WHERE isHidden = 1")
    suspend fun getHiddenPackageNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HiddenAppEntity)

    @Query("UPDATE hidden_apps SET isHidden = :isHidden WHERE packageName = :packageName")
    suspend fun setHiddenState(packageName: String, isHidden: Boolean)

    @Query("UPDATE hidden_apps SET lastOpenedAtMillis = :timestampMillis WHERE packageName = :packageName")
    suspend fun updateLastOpened(packageName: String, timestampMillis: Long)

    @Query("DELETE FROM hidden_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}
