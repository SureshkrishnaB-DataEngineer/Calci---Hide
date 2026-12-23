package io.github.sureshkrishnab.vaultshield.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object VaultMediaType {
    const val PHOTO = "PHOTO"
    const val VIDEO = "VIDEO"
    const val AUDIO = "AUDIO"
    const val DOCUMENT = "DOCUMENT"
}

@Entity(tableName = "vault_folders")
data class VaultFolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vault_items",
    foreignKeys = [
        ForeignKey(
            entity = VaultFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["blobFileName"], unique = true),
        Index(value = ["trashedAtMillis"])
    ]
)
data class VaultItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val folderId: Long? = null,
    val mediaType: String,
    val originalName: String,
    val mimeType: String,
    val blobFileName: String,
    val thumbFileName: String? = null,
    val sizeBytes: Long = 0L,
    val durationMillis: Long = 0L,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val trashedAtMillis: Long? = null
)

@Entity(tableName = "secret_notes")
data class SecretNoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val body: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "locked_apps")
data class LockedAppEntity(
    @PrimaryKey
    val packageName: String,
    val isLocked: Boolean = true,
    val lastUnlockedAtMillis: Long = 0L
)

@Entity(tableName = "intruder_logs")
data class IntruderLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMillis: Long = System.currentTimeMillis(),
    val targetSurface: String,
    val failedAttempts: Int,
    val photoBlobName: String? = null
)

@Entity(tableName = "hidden_apps")
data class HiddenAppEntity(
    @PrimaryKey
    val packageName: String,
    val displayLabel: String,
    val isHidden: Boolean = true,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val lastOpenedAtMillis: Long = 0L
)
