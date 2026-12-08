package com.novacain.arc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.ui.ArcApp
import com.novacain.arc.ui.state.AndroidArcServices

class MainActivity : ComponentActivity() {
    private lateinit var services: AndroidArcServices
    private var incomingArchive by mutableStateOf<Pair<ByteArray, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        services = AndroidArcServices(this)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            ArcApp(
                services = services,
                incomingArchive = incomingArchive,
                onConsumeIncomingArchive = {
                    incomingArchive = null
                    setIntent(Intent(this, MainActivity::class.java))
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        val label = uri.lastPathSegment ?: "package.arc"
        Thread({
            val bytes = runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val data = stream.readNBytes(ArcPackageReader.MAX_ARCHIVE_BYTES + 1)
                    if (data.size <= ArcPackageReader.MAX_ARCHIVE_BYTES) data else null
                }
            }.getOrNull() ?: return@Thread
            runOnUiThread {
                incomingArchive = bytes to label
            }
        }, "arc-import-uri").start()
    }
}
