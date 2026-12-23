package io.github.sureshkrishnab.vaultshield.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Zero-temp-file in-app PDF viewer (F3) backed by Android `StorageManager.openProxyFileDescriptor`
 * and Tink `SeekableByteChannel` feeding `PdfRenderer`. Zero plaintext bytes ever touch disk.
 */
@Composable
fun EncryptedPdfViewerDialog(
    title: String,
    blobFileName: String,
    blobsDir: File,
    streamCipher: VaultStreamCipher,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val holder = remember(blobFileName) {
        EncryptedPdfSession(context, File(blobsDir, blobFileName), blobFileName, streamCipher)
    }

    DisposableEffect(holder) {
        onDispose {
            currentBitmap?.recycle()
            holder.close()
        }
    }

    LaunchedEffect(holder, pageIndex) {
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                holder.openIfNeeded()
                pageCount = holder.pageCount
                holder.renderPage(pageIndex)
            }
        }
        outcome.onSuccess { bmp ->
            val old = currentBitmap
            currentBitmap = bmp
            old?.recycle()
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to render PDF."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B1220)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close PDF viewer", tint = Color.White)
                    }
                    Text(
                        text = title,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    if (pageCount > 0) {
                        Text(
                            text = "${pageIndex + 1} / $pageCount",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        errorMessage != null -> Text(errorMessage!!, color = Color(0xFFF87171))
                        currentBitmap != null -> Image(
                            bitmap = currentBitmap!!.asImageBitmap(),
                            contentDescription = "PDF page ${pageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(12.dp)
                        )
                        else -> Text("Decrypting page…", color = Color(0xFF94A3B8))
                    }
                }

                if (pageCount > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous page",
                                tint = if (pageIndex > 0) Color.White else Color.Gray
                            )
                        }
                        Text("Page ${pageIndex + 1} of $pageCount", color = Color.White)
                        IconButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next page",
                                tint = if (pageIndex < pageCount - 1) Color.White else Color.Gray
                            )
                        }
                    }
                }
            }
        }
    }
}

private class EncryptedPdfSession(
    private val context: Context,
    private val encryptedFile: File,
    private val blobFileName: String,
    private val streamCipher: VaultStreamCipher
) {
    private var handlerThread: HandlerThread? = null
    private var channel: SeekableByteChannel? = null
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var cachedSize: Long = 0L

    val pageCount: Int
        get() = renderer?.pageCount ?: 0

    @Synchronized
    fun openIfNeeded() {
        if (renderer != null) return
        val ch = streamCipher.openSeekableDecryptChannel(encryptedFile, blobFileName)
        channel = ch
        val prime = ByteBuffer.allocate(1)
        val read = ch.read(prime)
        cachedSize = if (read <= 0) 0L else ch.size()
        ch.position(0L)

        val thread = HandlerThread("VaultPdfProxy").apply { start() }
        handlerThread = thread
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val proxyPfd = storageManager.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = cachedSize

                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (offset >= cachedSize) return 0
                    val toRead = minOf(size.toLong(), cachedSize - offset).toInt()
                    ch.position(offset)
                    val buf = ByteBuffer.wrap(data, 0, toRead)
                    val n = ch.read(buf)
                    return if (n < 0) 0 else n
                }

                override fun onRelease() {
                    // Closed centrally in close()
                }
            },
            Handler(thread.looper)
        )
        pfd = proxyPfd
        renderer = PdfRenderer(proxyPfd)
    }

    @Synchronized
    fun renderPage(index: Int): Bitmap {
        val r = renderer ?: error("PDF renderer not initialized.")
        val safeIndex = index.coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
        return r.openPage(safeIndex).use { page ->
            val scale = 2
            val bmp = Bitmap.createBitmap(
                (page.width * scale).coerceAtLeast(1),
                (page.height * scale).coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    @Synchronized
    fun close() {
        runCatching { renderer?.close() }
        renderer = null
        runCatching { pfd?.close() }
        pfd = null
        runCatching { channel?.close() }
        channel = null
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
    }
}
