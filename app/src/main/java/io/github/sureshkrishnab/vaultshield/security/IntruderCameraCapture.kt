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
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Optional headless front-camera snapshot captured after repeated failed PIN attempts.
 * Bytes are encrypted directly into filesDir/vault_blobs/<uuid>.enc with zero plaintext disk writes.
 */
class IntruderCameraCapture(
    private val context: Context,
    private val streamCipher: VaultStreamCipher,
    private val blobsDir: File
) {
    private val executor = Executors.newSingleThreadExecutor()

    fun captureEncryptedSelfie(
        lifecycleOwner: LifecycleOwner,
        onResult: (blobFileName: String?) -> Unit
    ) {
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCameraPermission) {
            onResult(null)
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                runCatching {
                    val cameraProvider = providerFuture.get()
                    if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        onResult(null)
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
                                val blobName = try {
                                    val bytes = imageProxyToBytes(image)
                                    val id = "intruder_${UUID.randomUUID()}.enc"
                                    val dest = File(blobsDir, id)
                                    streamCipher.encryptBytes(bytes, dest, id)
                                    bytes.fill(0)
                                    id
                                } catch (_: Throwable) {
                                    null
                                } finally {
                                    image.close()
                                    ContextCompat.getMainExecutor(context).execute {
                                        runCatching { cameraProvider.unbindAll() }
                                    }
                                }
                                onResult(blobName)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                ContextCompat.getMainExecutor(context).execute {
                                    runCatching { cameraProvider.unbindAll() }
                                }
                                onResult(null)
                            }
                        }
                    )
                }.onFailure {
                    onResult(null)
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
