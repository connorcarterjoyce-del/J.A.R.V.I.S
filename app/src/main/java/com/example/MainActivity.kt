package com.example

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.JarvisApp
import com.example.ui.JarvisViewModel
import com.example.ui.UiEffect
import com.example.ui.theme.JarvisTheme
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: JarvisViewModel by viewModels()

    private val runtimePermsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshContext()
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            viewModel.onMediaProjectionGranted(result.resultCode, data)
        } else {
            Toast.makeText(this, "Live screen vision cancelled.", Toast.LENGTH_SHORT).show()
        }
    }

    private val speechDictationLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            .orEmpty()
        if (spoken.isNotBlank()) {
            viewModel.sendCommand(spoken, speakReply = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        observeEffects()
        viewModel.handleDeepLink(intent)

        setContent {
            JarvisTheme {
                JarvisApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleDeepLink(intent)
    }

    private fun observeEffects() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.effects.collect { eff ->
                    when (eff) {
                        UiEffect.RequestRuntimePermissions -> requestCorePermissions()
                        UiEffect.RequestScreenCaptureConsent -> {
                            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                            if (mpm != null) {
                                mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                            }
                        }
                        UiEffect.LaunchSpeechDictation -> launchDictation()
                        is UiEffect.ShareText -> {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, eff.title)
                                putExtra(Intent.EXTRA_TEXT, eff.text)
                            }
                            startActivity(Intent.createChooser(send, eff.title))
                        }
                        is UiEffect.Toast -> Toast.makeText(this@MainActivity, eff.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun requestCorePermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        runtimePermsLauncher.launch(perms.toTypedArray())
    }

    private fun launchDictation() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.UK.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Listening — speak to Jarvis")
        }
        runCatching { speechDictationLauncher.launch(intent) }
            .onFailure {
                Toast.makeText(this, "Speech recognizer unavailable on this device.", Toast.LENGTH_SHORT).show()
            }
    }
}
