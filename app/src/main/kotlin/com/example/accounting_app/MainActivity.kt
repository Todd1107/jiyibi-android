package com.example.accounting_app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : ComponentActivity() {
    companion object {
        @Volatile var inForeground = false
            private set
    }
    private var ready = false
    private val model by viewModels<LedgerModel>()
    private var photo: File? = null
    private val capture = registerForActivityResult(TakePicture()) { success ->
        photo?.let { if (success) model.scan(photo = it) else it.delete() }
        photo = null
    }
    private val gallery = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.scan(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ready = true
        photo = savedInstanceState?.getString("cameraFile")?.let { File(model.ocr.cache, it) }
        if (savedInstanceState == null) receive(intent)
        if (inForeground) model.reload()
        setContent { LedgerTheme { LedgerApp(model, ::pick) } }
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("cameraFile", photo?.name)
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ready) receive(intent) else setIntent(intent)
    }
    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val uri = runCatching {
                androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            }.getOrNull()
            if (uri != null) model.scan(uri)
        }
    }
    private fun pick(camera: Boolean) {
        if (model.scanning) return
        runCatching {
            if (camera) {
                val file = model.ocr.temp()
                photo = file
                capture.launch(FileProvider.getUriForFile(this, "$packageName.fileprovider", file))
            } else gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }.onFailure {
            photo?.delete()
            photo = null
            model.message("无法打开系统相机或图片选择器")
        }
    }
    override fun onResume() {
        super.onResume()
        inForeground = true
        if (ready) model.reload()
    }
    override fun onPause() {
        inForeground = false
        super.onPause()
    }
}
