package com.example.accounting_app

import android.content.*
import android.net.Uri
import android.os.*
import kotlinx.coroutines.*
import java.io.File

class LocalOcr(private val app: Context) {
    val cache = File(app.cacheDir, "ocr_import").apply { mkdirs() }
    fun temp() = File.createTempFile("scan_", ".jpg", cache)

    suspend fun read(uri: Uri?, photo: File?): List<ImportCandidate> = withContext(Dispatchers.IO) {
        val file = photo ?: temp()
        try {
            if (photo == null) {
                require(uri?.scheme == ContentResolver.SCHEME_CONTENT && uri.authority != app.packageName + ".fileprovider")
                requireNotNull(app.contentResolver.openInputStream(requireNotNull(uri))).use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(32768)
                        var size = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            size += n
                            require(size <= 32 * 1024 * 1024)
                            output.write(buffer, 0, n)
                        }
                    }
                }
            }
            require(file.length() in 1L..33554432L)
            val hash = sha256(file.readBytes())
            val lines = recognize(file, photo != null)
            OcrParser.parse(lines, hash, photo != null)
        } finally {
            file.delete()
        }
    }

    private suspend fun recognize(file: File, camera: Boolean): List<Line> {
        val result = CompletableDeferred<Bundle>()
        val reply = Messenger(Handler(Looper.getMainLooper()) {
            if (it.what == OcrWorkerService.RESULT_SUCCESS) result.complete(it.data)
            else result.completeExceptionally(IllegalStateException())
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                runCatching {
                    Messenger(binder).send(Message.obtain(null, OcrWorkerService.MSG_RECOGNIZE).apply {
                        data = Bundle().apply {
                            putString(OcrWorkerService.EXTRA_PATH, file.absolutePath)
                            putBoolean("camera", camera)
                        }
                        replyTo = reply
                    })
                }.onFailure { result.completeExceptionally(it) }
            }
            override fun onServiceDisconnected(name: ComponentName) {
                result.completeExceptionally(IllegalStateException())
            }
        }
        check(app.bindService(Intent(app, OcrWorkerService::class.java), connection, Context.BIND_AUTO_CREATE))
        try {
            val data = withTimeout(90000) { result.await() }
            @Suppress("DEPRECATION")
            return data.getParcelableArrayList<Bundle>("lines").orEmpty().map {
                Line(it.getString("text").orEmpty(), it.getDouble("confidence"), it.getDouble("top"), it.getDouble("bottom"))
            }
        } finally {
            app.unbindService(connection)
        }
    }
}
