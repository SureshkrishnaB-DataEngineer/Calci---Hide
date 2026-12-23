package io.github.sureshkrishnab.vaultshield.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VaultDatabaseRobolectricTest {

    private lateinit var realDb: VaultDatabase
    private lateinit var decoyDb: VaultDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        realDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        decoyDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        realDb.close()
        decoyDb.close()
    }

    @Test
    fun realAndDecoyDatabases_remainStrictlyIsolated() = runTest {
        realDb.secretNoteDao().upsert(SecretNoteEntity(title = "Real Secret", body = "Top secret"))
        decoyDb.secretNoteDao().upsert(SecretNoteEntity(title = "Grocery List", body = "Milk, Eggs"))

        val realNotes = realDb.secretNoteDao().getAll()
        val decoyNotes = decoyDb.secretNoteDao().getAll()

        assertEquals(1, realNotes.size)
        assertEquals("Real Secret", realNotes.first().title)
        assertEquals(1, decoyNotes.size)
        assertEquals("Grocery List", decoyNotes.first().title)
    }

    @Test
    fun foldersItemsAndTrashLifecycle() = runTest {
        val folderId = realDb.vaultFolderDao().insert(VaultFolderEntity(name = "Trips"))
        val itemId = realDb.vaultItemDao().insert(
            VaultItemEntity(
                folderId = folderId,
                mediaType = VaultMediaType.PHOTO,
                originalName = "beach.jpg",
                mimeType = "image/jpeg",
                blobFileName = "blob-1.enc",
                sizeBytes = 2048L
            )
        )

        assertEquals(1, realDb.vaultItemDao().observeActiveItems().first().size)
        assertTrue(realDb.vaultItemDao().observeTrashedItems().first().isEmpty())

        val trashTime = 1_000_000L
        realDb.vaultItemDao().setTrashedAt(itemId, trashTime)
        assertTrue(realDb.vaultItemDao().observeActiveItems().first().isEmpty())
        assertEquals(1, realDb.vaultItemDao().observeTrashedItems().first().size)

        val expired = realDb.vaultItemDao().getExpiredTrashedItems(trashTime + 10L)
        assertEquals(1, expired.size)

        realDb.vaultItemDao().setTrashedAt(itemId, null)
        assertEquals(1, realDb.vaultItemDao().observeActiveItems().first().size)
    }

    @Test
    fun lockedAppsAndIntruderLogs() = runTest {
        realDb.lockedAppDao().upsert(LockedAppEntity("com.whatsapp", isLocked = true))
        realDb.lockedAppDao().upsert(LockedAppEntity("com.android.settings", isLocked = true))
        assertEquals(2, realDb.lockedAppDao().getLockedPackageNames().size)

        realDb.intruderLogDao().insert(
            IntruderLogEntity(targetSurface = "CalculatorGate", failedAttempts = 3, photoBlobName = "intruder_1.enc")
        )
        assertEquals(1, realDb.intruderLogDao().getAll().size)
    }

    @Test
    fun hiddenApps_crudAndRealDecoyIsolation() = runTest {
        realDb.hiddenAppDao().upsert(
            HiddenAppEntity(packageName = "com.whatsapp", displayLabel = "WhatsApp", isHidden = true)
        )
        assertEquals(listOf("com.whatsapp"), realDb.hiddenAppDao().getHiddenPackageNames())
        assertTrue(decoyDb.hiddenAppDao().getAll().isEmpty())

        realDb.hiddenAppDao().setHiddenState("com.whatsapp", false)
        assertTrue(realDb.hiddenAppDao().getHiddenPackageNames().isEmpty())

        realDb.hiddenAppDao().setHiddenState("com.whatsapp", true)
        assertEquals(listOf("com.whatsapp"), realDb.hiddenAppDao().getHiddenPackageNames())

        realDb.hiddenAppDao().deleteByPackage("com.whatsapp")
        assertTrue(realDb.hiddenAppDao().getAll().isEmpty())
    }
}
