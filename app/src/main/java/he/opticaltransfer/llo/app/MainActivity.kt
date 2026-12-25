package he.opticaltransfer.llo.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import he.opticaltransfer.llo.feature.receive.ReceiveViewModel
import he.opticaltransfer.llo.feature.send.SendViewModel
import he.opticaltransfer.llo.feature.settings.SettingsViewModel
import he.opticaltransfer.llo.ui.theme.OpticalTransferTheme

class MainActivity : ComponentActivity() {
    private val sendViewModel: SendViewModel by viewModels()
    private val receiveViewModel: ReceiveViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    private var jumpToSendNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()
            OpticalTransferTheme(
                themeMode = settings.prefs.themeMode,
                dynamicColor = settings.prefs.dynamicColor,
            ) {
                AppNavigation(
                    sendViewModel = sendViewModel,
                    receiveViewModel = receiveViewModel,
                    settingsViewModel = settingsViewModel,
                    jumpToSendNonce = jumpToSendNonce,
                    hapticsEnabled = settings.prefs.hapticsEnabled,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        when {
            streamUri != null -> {
                sendViewModel.selectFileUri(streamUri)
                jumpToSendNonce++
            }
            !sharedText.isNullOrBlank() -> {
                sendViewModel.startSharedText(sharedText)
                jumpToSendNonce++
            }
        }
    }
}
