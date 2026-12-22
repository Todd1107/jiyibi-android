package com.example.accounting_app

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.exifinterface.media.ExifInterface
import com.example.accounting_app.ocr.InferenceBackend
import com.example.accounting_app.ocr.OcrEngine
import com.example.accounting_app.ocr.OcrResult
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import org.opencv.android.OpenCVLoader

class OcrWorkerService : Service() {
    companion object {
        const val MSG_RECOGNIZE = 1001
        const val EXTRA_PATH = "ocr_path"
        const val RESULT_SUCCESS = 1
        const val RESULT_ERROR = 2

        private const val MAX_OCR_IMAGE_DIMENSION = 2048
    }

    private val executor = Executors.newSingleThreadExecutor()
    private var engine: OcrEngine? = null
    private val workerHandler = Handler(Looper.getMainLooper()) { message ->
        when (message.what) {
            MSG_RECOGNIZE -> {
                val data = message.data
                val path = data?.getString(EXTRA_PATH)
                val replyTo = message.replyTo
                if (path.isNullOrBlank() || replyTo == null) {
                    replyTo?.let {
                        sendResult(
                            it,
                            RESULT_ERROR,
                            Bundle().apply {
                                putString("message", "OCR request is invalid.")
                            },
                        )
                    }
                } else {
                    submit(path, replyTo, data.getBoolean("camera"))
                }
                true
            }

            else -> false
        }
    }
    private val messenger = Messenger(workerHandler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun submit(path: String, replyTo: Messenger, camera: Boolean) {
        executor.execute {
            val data = Bundle()
            var bitmap: Bitmap? = null
            try {
                if (path.isBlank()) {
                    throw IllegalArgumentException("OCR image path is missing.")
                }
                val imageFile = File(path)
                if (!imageFile.exists() || imageFile.length() == 0L) {
                    throw IllegalArgumentException("OCR image is unavailable.")
                }

                bitmap = loadUprightBitmap(path)
                val runtime = getEngine()
                val original = bitmap
                bitmap = DocumentImage.correct(original, camera)
                if (bitmap !== original) original.recycle()
                val lines = runtime.run(bitmap)
                data.putParcelableArrayList(
                    "lines",
                    ArrayList(lines.map(::lineToBundle)),
                )
                sendResult(replyTo, RESULT_SUCCESS, data)
            } catch (error: Throwable) {
                data.putString(
                    "message",
                    error.message ?: "Local PaddleOCR failed.",
                )
                sendResult(replyTo, RESULT_ERROR, data)
            } finally {
                bitmap?.recycle()
            }
        }
    }

    private fun sendResult(replyTo: Messenger, resultCode: Int, data: Bundle) {
        runCatching {
            replyTo.send(
                Message.obtain(null, resultCode).apply {
                    this.data = data
                },
            )
        }
    }

    override fun onDestroy() {
        executor.execute { engine?.close() }
        executor.shutdown()
        workerHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun getEngine(): OcrEngine {
        return engine ?: run {
            check(OpenCVLoader.initLocal()) {
                "OpenCV native runtime failed to load."
            }
            OcrEngine(
                context = applicationContext,
                requestedBackend = InferenceBackend.CPU,
            ).also { engine = it }
        }
    }

    private fun loadUprightBitmap(path: String): Bitmap {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Unable to decode OCR image.")
        }

        var sampleSize = 1
        val maxSourceDimension = max(bounds.outWidth, bounds.outHeight)
        while (maxSourceDimension / sampleSize > MAX_OCR_IMAGE_DIMENSION) {
            sampleSize *= 2
        }
        var bitmap = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: throw IllegalArgumentException("Unable to decode OCR image.")

        val maxDecodedDimension = max(bitmap.width, bitmap.height)
        if (maxDecodedDimension > MAX_OCR_IMAGE_DIMENSION) {
            val scale = MAX_OCR_IMAGE_DIMENSION.toFloat() / maxDecodedDimension
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bitmap) {
                bitmap.recycle()
                bitmap = scaled
            }
        }

        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }

            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true,
        )
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    private fun lineToBundle(line: OcrResult): Bundle {
        return Bundle().apply {
            putString("text", line.text)
            putDouble("confidence", line.confidence.toDouble())
            putDouble("left", line.minX.toDouble())
            putDouble("top", line.minY.toDouble())
            putDouble(
                "right",
                line.box
                    .filterIndexed { index, _ -> index % 2 == 0 }
                    .maxOrNull()
                    ?.toDouble() ?: 0.0,
            )
            putDouble(
                "bottom",
                line.box
                    .filterIndexed { index, _ -> index % 2 == 1 }
                    .maxOrNull()
                    ?.toDouble() ?: 0.0,
            )
        }
    }
}

