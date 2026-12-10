package com.mattaatta

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.mattaatta.ui.MattaattaApp
import com.mattaatta.viewmodel.MainViewModel
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var tts: TextToSpeech? = null
    private var viewModelRef: MainViewModel? = null

    private val pickMultiple = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        val urisList = uris.map { it.toString() }
        viewModelRef?.updateMediaUris(urisList)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        checkPermissions()

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val chosen = listOf("pt-PT", "pt-BR", "pt")
                    .map { Locale.forLanguageTag(it) }
                    .firstOrNull { (tts?.isLanguageAvailable(it) ?: 0) >= TextToSpeech.LANG_AVAILABLE }
                if (chosen != null) {
                    tts?.language = chosen
                }
            }
        }

        setContent {
            val viewModel: MainViewModel = viewModel()
            viewModelRef = viewModel

            val headsetConnected = isHeadsetConnected()
            viewModel.updateHeadsetConnection(headsetConnected)

            androidx.compose.runtime.LaunchedEffect(Unit) {
                showBiometricPrompt(viewModel)
            }

            MattaattaApp(
                viewModel = viewModel,
                onAuthenticateClick = { showBiometricPrompt(viewModel) },
                onPickMediaClick = { pickMedia() },
                onScanQrClick = { scanQr() },
                onSpeak = { text -> speak(text) }
            )
        }
    }

    private fun checkPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.SEND_SMS), 101)
        }
    }

    private fun isHeadsetConnected(): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            for (device in devices) {
                if (device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                    return true
                }
            }
            return false
        } else {
            @Suppress("DEPRECATION")
            return audioManager.isWiredHeadsetOn || audioManager.isBluetoothScoOn
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        viewModelRef = null
        super.onDestroy()
    }

    private fun allowedAuthenticators(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }

    private fun showBiometricPrompt(viewModel: MainViewModel?) {
        val authenticators = allowedAuthenticators()
        when (BiometricManager.from(this).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                viewModel?.unlockApp()
                return
            }
            else -> Unit
        }

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val vm = viewModel ?: viewModelRef
                    vm?.unlockApp()
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {}
                override fun onAuthenticationFailed() {}
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Mattaatta")
            .setSubtitle("Confirme a sua identidade para desbloquear")
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(false)
            .build()

        try {
            prompt.authenticate(info)
        } catch (e: Exception) {
            Log.e(TAG, "Biometric prompt failed", e)
            viewModelRef?.unlockApp()
        }
    }

    private fun pickMedia() {
        pickMultiple.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    private fun scanQr() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code ->
                val raw = code.rawValue ?: ""
                Log.i(TAG, "QR scanned: $raw")
                if (raw.length > 0) {
                    viewModelRef?.linkOperator(raw)
                    speak("Dispositivo vinculado com sucesso")
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "QR scan failed", e)
            }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mattaatta-tts")
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
