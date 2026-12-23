package io.github.sureshkrishnab.vaultshield.ui.vault

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.sureshkrishnab.vaultshield.data.local.SecretNoteEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultFolderEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultMediaType
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import io.github.sureshkrishnab.vaultshield.vault.EncryptedBlobRef
import io.github.sureshkrishnab.vaultshield.vault.EncryptedMediaDataSource
import io.github.sureshkrishnab.vaultshield.vault.EncryptedPdfViewerDialog
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class VaultSection(val label: String) {
    MEDIA("Media"),
    DOCS("Docs"),
    NOTES("Notes"),
    FOLDERS("Folders"),
    TRASH("Trash")
}

@Composable
fun VaultScreen(
    vaultMode: VaultMode,
    activeItems: List<VaultItemEntity>,
    trashedItems: List<VaultItemEntity>,
    notes: List<SecretNoteEntity>,
    folders: List<VaultFolderEntity>,
    imageLoader: ImageLoader,
    blobsDir: File,
    streamCipher: VaultStreamCipher,
    showLeftoverOriginalsWarning: Boolean = false,
    onDismissLeftoverOriginalsWarning: () -> Unit = {},
    onImportUris: (uris: List<Uri>, folderId: Long?, onDeleteIntent: ((android.app.PendingIntent) -> Unit)?) -> Unit,
    onMoveToTrash: (VaultItemEntity) -> Unit,
    onTrashItems: (ids: List<Long>) -> Unit = {},
    onMoveItemsToFolder: (ids: List<Long>, folderId: Long?) -> Unit = { _, _ -> },
    onRestoreFromTrash: (VaultItemEntity) -> Unit,
    onDeletePermanently: (VaultItemEntity) -> Unit,
    onUnhideItem: (VaultItemEntity) -> Unit,
    onSaveNote: (id: Long, title: String, body: String) -> Unit,
    onDeleteNote: (SecretNoteEntity) -> Unit,
    onCreateFolder: (name: String) -> Unit,
    onDeleteFolder: (VaultFolderEntity) -> Unit,
    onBeforeExternalLaunch: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedSection by remember { mutableStateOf(VaultSection.MEDIA) }
    var selectedFolderId by remember { mutableStateOf<Long?>(null) }
    var viewingItem by remember { mutableStateOf<VaultItemEntity?>(null) }
    var viewingPdfItem by remember { mutableStateOf<VaultItemEntity?>(null) }
    var editingNote by remember { mutableStateOf<SecretNoteEntity?>(null) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showMoveFolderDialog by remember { mutableStateOf(false) }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { /* OS delete confirmation handled */ }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportUris(uris, selectedFolderId) { pendingIntent ->
                onBeforeExternalLaunch()
                runCatching {
                    deleteRequestLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                }
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportUris(uris, selectedFolderId, null)
        }
    }

    val filteredMedia = remember(activeItems, selectedFolderId) {
        activeItems.filter {
            (it.mediaType == VaultMediaType.PHOTO || it.mediaType == VaultMediaType.VIDEO) &&
                (selectedFolderId == null || it.folderId == selectedFolderId)
        }
    }

    val filteredDocs = remember(activeItems, selectedFolderId) {
        activeItems.filter {
            (it.mediaType == VaultMediaType.DOCUMENT || it.mediaType == VaultMediaType.AUDIO) &&
                (selectedFolderId == null || it.folderId == selectedFolderId)
        }
    }

    fun toggleSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    Scaffold(
        floatingActionButton = {
            if (selectedIds.isEmpty()) {
                when (selectedSection) {
                    VaultSection.MEDIA -> ExtendedFloatingActionButton(
                        onClick = {
                            onBeforeExternalLaunch()
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text("Hide Media") }
                    )
                    VaultSection.DOCS -> ExtendedFloatingActionButton(
                        onClick = {
                            onBeforeExternalLaunch()
                            documentPickerLauncher.launch(arrayOf("*/*"))
                        },
                        icon = { Icon(Icons.Default.UploadFile, contentDescription = null) },
                        text = { Text("Hide File") }
                    )
                    VaultSection.NOTES -> ExtendedFloatingActionButton(
                        onClick = {
                            editingNote = null
                            showNoteEditor = true
                        },
                        icon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                        text = { Text("New Note") }
                    )
                    VaultSection.FOLDERS -> ExtendedFloatingActionButton(
                        onClick = { showFolderDialog = true },
                        icon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        text = { Text("New Folder") }
                    )
                    VaultSection.TRASH -> Unit
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            if (selectedIds.isNotEmpty()) {
                // F4: Multi-select contextual action bar
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedIds = emptySet() }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                            }
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row {
                            IconButton(onClick = { showMoveFolderDialog = true }) {
                                Icon(Icons.Default.DriveFileMove, contentDescription = "Move selected items to folder")
                            }
                            IconButton(onClick = {
                                onTrashItems(selectedIds.toList())
                                selectedIds = emptySet()
                            }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Move selected items to Recycle Bin",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (vaultMode == VaultMode.DECOY) "My Vault" else "Encrypted Vault",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "${activeItems.size} items • ${notes.size} notes • AES-256",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VaultSection.entries) { section ->
                    FilterChip(
                        selected = selectedSection == section,
                        onClick = {
                            selectedSection = section
                            selectedIds = emptySet()
                        },
                        label = {
                            val suffix = if (section == VaultSection.TRASH && trashedItems.isNotEmpty()) {
                                " (${trashedItems.size})"
                            } else ""
                            Text("${section.label}$suffix")
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            when (selectedSection) {
                VaultSection.MEDIA -> {
                    if (selectedFolderId != null) {
                        val folderName = folders.firstOrNull { it.id == selectedFolderId }?.name ?: "Folder"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Text("Album: $folderName", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { selectedFolderId = null }) { Text("Show all") }
                        }
                    }
                    if (filteredMedia.isEmpty()) {
                        EmptyVaultCard(
                            title = "No encrypted media yet",
                            subtitle = "Tap Hide Media to stream photos or videos through Tink StreamingAead with zero plaintext temp files."
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(filteredMedia, key = { it.id }) { item ->
                                val isSelected = item.id in selectedIds
                                MediaThumbnailTile(
                                    item = item,
                                    imageLoader = imageLoader,
                                    isSelected = isSelected,
                                    selectionMode = selectedIds.isNotEmpty(),
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) toggleSelection(item.id)
                                        else viewingItem = item
                                    },
                                    onLongClick = { toggleSelection(item.id) }
                                )
                            }
                        }
                    }
                }

                VaultSection.DOCS -> {
                    if (filteredDocs.isEmpty()) {
                        EmptyVaultCard(
                            title = "No hidden documents or audio",
                            subtitle = "Import PDFs, receipts, IDs, or voice notes via SAF without broad storage permissions. PDFs open in-app with zero temp files."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(filteredDocs, key = { it.id }) { item ->
                                val isSelected = item.id in selectedIds
                                VaultItemRow(
                                    item = item,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) {
                                            toggleSelection(item.id)
                                        } else if (isPdfItem(item)) {
                                            viewingPdfItem = item
                                        } else if (item.mediaType == VaultMediaType.AUDIO) {
                                            viewingItem = item
                                        }
                                    },
                                    onLongClick = { toggleSelection(item.id) },
                                    onUnhide = { onUnhideItem(item) },
                                    onTrash = { onMoveToTrash(item) }
                                )
                            }
                        }
                    }
                }

                VaultSection.NOTES -> {
                    if (notes.isEmpty()) {
                        EmptyVaultCard(
                            title = "No secret notes",
                            subtitle = "Notes are encrypted directly inside SQLCipher."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(notes, key = { it.id }) { note ->
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            editingNote = note
                                            showNoteEditor = true
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = note.title.ifBlank { "Untitled note" },
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = note.body,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onDeleteNote(note) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete note")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                VaultSection.FOLDERS -> {
                    if (folders.isEmpty()) {
                        EmptyVaultCard(
                            title = "No albums yet",
                            subtitle = "Create custom folders to organize your encrypted photos, videos, and files. Long-press any item to move it into a folder."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(folders, key = { it.id }) { folder ->
                                val count = activeItems.count { it.folderId == folder.id }
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedFolderId = folder.id
                                            selectedSection = VaultSection.MEDIA
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(folder.name, style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "$count items",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteFolder(folder) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete folder")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                VaultSection.TRASH -> {
                    if (trashedItems.isEmpty()) {
                        EmptyVaultCard(
                            title = "Recycle Bin is empty",
                            subtitle = "Deleted vault items stay here for 30 days before automatic secure purge."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(trashedItems, key = { it.id }) { item ->
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                item.originalName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                formatBytes(item.sizeBytes),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onRestoreFromTrash(item) }) {
                                            Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore item")
                                        }
                                        IconButton(onClick = { onDeletePermanently(item) }) {
                                            Icon(
                                                Icons.Default.DeleteForever,
                                                contentDescription = "Delete forever",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingItem?.let { item ->
        ZeroLeakMediaViewerDialog(
            item = item,
            imageLoader = imageLoader,
            blobsDir = blobsDir,
            streamCipher = streamCipher,
            onDismiss = { viewingItem = null },
            onUnhide = {
                scope.launch { onUnhideItem(item) }
                viewingItem = null
            },
            onTrash = {
                onMoveToTrash(item)
                viewingItem = null
            }
        )
    }

    viewingPdfItem?.let { pdf ->
        EncryptedPdfViewerDialog(
            title = pdf.originalName,
            blobFileName = pdf.blobFileName,
            blobsDir = blobsDir,
            streamCipher = streamCipher,
            onDismiss = { viewingPdfItem = null }
        )
    }

    if (showMoveFolderDialog) {
        MoveToFolderDialog(
            folders = folders,
            itemCount = selectedIds.size,
            onDismiss = { showMoveFolderDialog = false },
            onSelectFolder = { folderId ->
                onMoveItemsToFolder(selectedIds.toList(), folderId)
                selectedIds = emptySet()
                showMoveFolderDialog = false
            }
        )
    }

    if (showLeftoverOriginalsWarning) {
        AlertDialog(
            onDismissRequest = onDismissLeftoverOriginalsWarning,
            title = { Text("Delete Original Copies") },
            text = {
                Text(
                    "Your items are now encrypted inside VaultShield. Because Android's Photo Picker does not allow automatic deletion of the original copy for these items, please remove them from your Gallery app manually so they aren't left visible.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDismissLeftoverOriginalsWarning()
                    onBeforeExternalLaunch()
                    val galleryIntent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_APP_GALLERY)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    runCatching { context.startActivity(galleryIntent) }
                        .onFailure {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW).apply {
                                        type = "image/*"
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                )
                            }
                        }
                }) { Text("Open Gallery") }
            },
            dismissButton = {
                TextButton(onClick = onDismissLeftoverOriginalsWarning) { Text("Got It") }
            }
        )
    }

    if (showNoteEditor) {
        NoteEditorDialog(
            existing = editingNote,
            onDismiss = { showNoteEditor = false },
            onSave = { title, body ->
                onSaveNote(editingNote?.id ?: 0L, title, body)
                showNoteEditor = false
            }
        )
    }

    if (showFolderDialog) {
        NewFolderDialog(
            onDismiss = { showFolderDialog = false },
            onCreate = { name ->
                onCreateFolder(name)
                showFolderDialog = false
            }
        )
    }
}

private fun isPdfItem(item: VaultItemEntity): Boolean {
    return item.mimeType.equals("application/pdf", ignoreCase = true) ||
        item.originalName.endsWith(".pdf", ignoreCase = true)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaThumbnailTile(
    item: VaultItemEntity,
    imageLoader: ImageLoader,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ref = remember(item.id, item.thumbFileName, item.blobFileName) {
        EncryptedBlobRef(
            blobFileName = item.thumbFileName ?: item.blobFileName,
            mimeType = if (item.thumbFileName != null) "image/jpeg" else item.mimeType
        )
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(14.dp))
                else Modifier
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ref,
            imageLoader = imageLoader,
            contentDescription = item.originalName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
            )
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            )
        } else if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            )
        }
        if (item.mediaType == VaultMediaType.VIDEO) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    if (item.durationMillis > 0L) {
                        Text(
                            text = formatDuration(item.durationMillis),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultItemRow(
    item: VaultItemEntity,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUnhide: () -> Unit,
    onTrash: () -> Unit
) {
    val isPdf = isPdfItem(item)
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle
                else if (item.mediaType == VaultMediaType.AUDIO) Icons.Default.AudioFile
                else Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.originalName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val hint = when {
                    isPdf -> "Tap to view PDF • "
                    item.mediaType == VaultMediaType.AUDIO -> "Tap to play • "
                    else -> ""
                }
                Text(
                    "$hint${formatBytes(item.sizeBytes)} • ${DateFormat.getDateInstance().format(Date(item.addedAtMillis))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onUnhide) {
                Icon(Icons.Default.LockOpen, contentDescription = "Unhide to device")
            }
            IconButton(onClick = onTrash) {
                Icon(Icons.Default.Delete, contentDescription = "Move to Recycle Bin")
            }
        }
    }
}

@Composable
private fun MoveToFolderDialog(
    folders: List<VaultFolderEntity>,
    itemCount: Int,
    onDismiss: () -> Unit,
    onSelectFolder: (Long?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move $itemCount item(s) to Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { onSelectFolder(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("No Folder (Root)")
                }
                if (folders.isEmpty()) {
                    Text(
                        "Create a folder in the Folders tab first to organize items into albums.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    folders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectFolder(folder.id) }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(10.dp))
                            Text(folder.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun ZeroLeakMediaViewerDialog(
    item: VaultItemEntity,
    imageLoader: ImageLoader,
    blobsDir: File,
    streamCipher: VaultStreamCipher,
    onDismiss: () -> Unit,
    onUnhide: () -> Unit,
    onTrash: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close viewer", tint = Color.White)
                    }
                    Text(
                        text = item.originalName,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Row {
                        IconButton(onClick = onUnhide) {
                            Icon(Icons.Default.LockOpen, contentDescription = "Unhide", tint = Color.White)
                        }
                        IconButton(onClick = onTrash) {
                            Icon(Icons.Default.Delete, contentDescription = "Move to trash", tint = Color(0xFFF87171))
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (item.mediaType == VaultMediaType.VIDEO || item.mediaType == VaultMediaType.AUDIO) {
                        val player = remember(item.blobFileName) {
                            val dsFactory = EncryptedMediaDataSource.Factory(blobsDir, streamCipher)
                            ExoPlayer.Builder(context)
                                .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
                                .build()
                                .apply {
                                    setMediaItem(MediaItem.fromUri(EncryptedMediaDataSource.buildBlobUri(item.blobFileName)))
                                    prepare()
                                    playWhenReady = true
                                }
                        }
                        DisposableEffect(player) {
                            onDispose { player.release() }
                        }
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    this.player = player
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val ref = remember(item.blobFileName) {
                            EncryptedBlobRef(item.blobFileName, item.mimeType)
                        }
                        AsyncImage(
                            model = ref,
                            imageLoader = imageLoader,
                            contentDescription = item.originalName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(
    existing: SecretNoteEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var body by remember { mutableStateOf(existing?.body.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Secret Note" else "Edit Secret Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Encrypted note content") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title.trim(), body) },
                enabled = title.isNotBlank() || body.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NewFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Album Folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Folder name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim()) },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EmptyVaultCard(title: String, subtitle: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.1f MB".format(mb)
}

private fun formatDuration(durationMillis: Long): String {
    val totalSec = (durationMillis / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}
