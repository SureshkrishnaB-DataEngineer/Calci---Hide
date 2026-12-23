package io.github.sureshkrishnab.vaultshield.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Optional headless front-camera snapshot captured after repeated failed PIN attempts.
 * When locked, bytes are encrypted with a fresh per-file key sealed to the Real vault's
 * Tink ECIES hybrid public key (S1) — zero plaintext hits disk and no vault key is needed.
 */
class IntruderCameraCapture(
    private val context: Context,
    private val blobsDir: File
) {
    private val executor = Executors.newSingleThreadExecutor()

    fun captureEncryptedSelfie(
        lifecycleOwner: LifecycleOwner,
        targetBlobsDir: File = blobsDir,
        streamCipher: VaultStreamCipher? = null,
        hybridPublicKeysetJson: String? = null,
        onResult: (blobFileName: String?, sealedDekBase64: String?) -> Unit
    ) {
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCameraPermission || (streamCipher == null && hybridPublicKeysetJson.isNullOrBlank())) {
            onResult(null, null)
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                runCatching {
                    val cameraProvider = providerFuture.get()
                    if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        onResult(null, null)
                        return@addListener
                    }

                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        imageCapture
                    )

                    imageCapture.takePicture(
                        executor,
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                var blobName: String? = null
                                var sealedDek: String? = null
                                try {
                                    targetBlobsDir.mkdirs()
                                    val bytes = imageProxyToBytes(image)
                                    val id = "intruder_${UUID.randomUUID()}.enc"
                                    val dest = File(targetBlobsDir, id)
                                    if (streamCipher != null) {
                                        streamCipher.encryptBytes(bytes, dest, id)
                                    } else {
                                        val fileKey = VaultKeyEnvelope.generateRandomKey()
                                        try {
                                            VaultStreamCipher.fromRawKey(fileKey).encryptBytes(bytes, dest, id)
                                            sealedDek = VaultKeyEnvelope.sealWithPublicKey(
                                                hybridPublicKeysetJson!!,
                                                fileKey,
                                                id.toByteArray(StandardCharsets.UTF_8)
                                            )
                                        } finally {
                                            fileKey.fill(0)
                                        }
                                    }
                                    bytes.fill(0)
                                    blobName = id
                                } catch (_: Throwable) {
                                    blobName = null
                                    sealedDek = null
                                } finally {
                                    image.close()
                                    ContextCompat.getMainExecutor(context).execute {
                                        runCatching { cameraProvider.unbindAll() }
                                    }
                                }
                                onResult(blobName, sealedDek)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                ContextCompat.getMainExecutor(context).execute {
                                    runCatching { cameraProvider.unbindAll() }
                                }
                                onResult(null, null)
                            }
                        }
                    )
                }.onFailure {
                    onResult(null, null)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun imageProxyToBytes(image: ImageProxy): ByteArray {
        if (image.format == ImageFormat.JPEG && image.planes.isNotEmpty()) {
            val buffer = image.planes[0].buffer
            val out = ByteArray(buffer.remaining())
            buffer.get(out)
            return out
        }
        val baos = ByteArrayOutputStream()
        for (plane in image.planes) {
            val buffer = plane.buffer
            val chunk = ByteArray(buffer.remaining())
            buffer.get(chunk)
            baos.write(chunk)
        }
        return baos.toByteArray()
    }
}
