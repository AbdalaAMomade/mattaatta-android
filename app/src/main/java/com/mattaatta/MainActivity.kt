package com.mattaatta

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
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

    private var viewModelRef: MainViewModel? = null
    private var wasPinnedInLockTask = false
    private lateinit var audioManager: AudioManager
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            updateHeadsetState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            updateHeadsetState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))

        com.mattaatta.tts.TtsSpeaker.init(this)

        window.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
            }
        }

        setContent {
            val viewModel: MainViewModel = viewModel()
            viewModelRef = viewModel

            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.updateHeadsetConnection(isHeadsetConnected())
                if (intent?.getBooleanExtra(com.mattaatta.worker.MissingPhoneReminderHelper.EXTRA_OPEN_NO_PHONE_FILTER, false) == true) {
                    viewModel.requestOpenNoPhoneFilter()
                    intent?.removeExtra(com.mattaatta.worker.MissingPhoneReminderHelper.EXTRA_OPEN_NO_PHONE_FILTER)
                }
                if (viewModel.isOperatorMode && viewModel.missingPhoneReminderDays > 0) {
                    com.mattaatta.worker.MissingPhoneReminderScheduler.schedule(
                        applicationContext,
                        viewModel.missingPhoneReminderDays
                    )
                }
                if (viewModel.isOperatorMode) {
                    viewModel.scheduledMessages.forEach { sched ->
                        if (sched.scheduledTimestamp > System.currentTimeMillis()) {
                            com.mattaatta.worker.ScheduledMessageScheduler.schedule(applicationContext, sched)
                        }
                    }
                    viewModel.checkAndDispatchDueScheduledMessages()
                }
            }

            androidx.compose.runtime.LaunchedEffect(viewModel.clientKeepScreenOn, viewModel.isOperatorMode) {
                if (!viewModel.isOperatorMode && viewModel.clientKeepScreenOn) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            androidx.compose.runtime.LaunchedEffect(viewModel.clientPinAppForeground, viewModel.isOperatorMode) {
                try {
                    if (!viewModel.isOperatorMode && viewModel.clientPinAppForeground) {
                        startLockTask()
                    } else {
                        stopLockTask()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to toggle lock task mode: ${e.localizedMessage}")
                }
            }

            androidx.compose.runtime.LaunchedEffect(Unit) {
                showBiometricPrompt(viewModel)
            }

            MattaattaApp(
                viewModel = viewModel,
                onAuthenticateClick = { showBiometricPrompt(viewModel) },
                onScanQrClick = { scanQr() },
                onSpeak = { text -> speak(text, 1) },
                onSpeakRepeated = { text, repetitions -> speak(text, repetitions) }
            )
        }
    }

    private fun checkPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.SEND_SMS), 101)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(com.mattaatta.worker.MissingPhoneReminderHelper.EXTRA_OPEN_NO_PHONE_FILTER, false)) {
            viewModelRef?.requestOpenNoPhoneFilter()
            intent.removeExtra(com.mattaatta.worker.MissingPhoneReminderHelper.EXTRA_OPEN_NO_PHONE_FILTER)
        }
    }

    override fun onResume() {
        super.onResume()
        updateHeadsetState()
        syncLockTaskState()
        val vm = viewModelRef
        val hasClientLink = !getSharedPreferences(com.mattaatta.tts.TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(com.mattaatta.tts.TtsPrefs.KEY_CHANNEL_ID, null).isNullOrBlank()
        if (vm?.isOperatorMode != true) {
            com.mattaatta.service.SmsInboxObserver.scanOnce(this)
            vm?.refreshClientSmsInbox()
        } else {
            vm.checkAndDispatchDueScheduledMessages()
        }
        if (hasClientLink && vm?.isOperatorMode != true) {
            if (!com.mattaatta.service.ClientTtsListenerService.isRunning) {
                com.mattaatta.service.ClientTtsListenerService.start(this)
            }
            if (isHeadsetConnected()) {
                com.mattaatta.tts.TtsSpeaker.resumePendingIfReady(this)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            syncLockTaskState()
        }
    }

    private fun isInLockTaskMode(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return false
        return am.lockTaskModeState != android.app.ActivityManager.LOCK_TASK_MODE_NONE
    }

    private fun syncLockTaskState() {
        val vm = viewModelRef ?: return
        val pinnedNow = isInLockTaskMode()
        if (pinnedNow) {
            wasPinnedInLockTask = true
        } else if (wasPinnedInLockTask) {
            wasPinnedInLockTask = false
            if (vm.clientPinAppForeground || vm.clientKeepScreenOn) {
                vm.updateClientPinAppForeground(false)
            }
        }
    }

    private fun updateHeadsetState() {
        viewModelRef?.updateHeadsetConnection(isHeadsetConnected())
    }

    private fun isHeadsetConnected(): Boolean =
        com.mattaatta.tts.HeadsetHelper.isHeadsetConnected(this)

    override fun onDestroy() {
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        com.mattaatta.tts.TtsSpeaker.releaseIfIdle()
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
        val vm = viewModel ?: viewModelRef
        val authenticators = allowedAuthenticators()
        when (BiometricManager.from(this).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                vm?.clearLockError()
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                vm?.setLockError("Configure um PIN, padrão ou biometria nas Definições do Android para desbloquear a aplicação.")
                return
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> {
                vm?.setLockError("Autenticação segura indisponível neste dispositivo.")
                return
            }
            else -> {
                vm?.setLockError("Não foi possível verificar a segurança do dispositivo.")
                return
            }
        }

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    (viewModel ?: viewModelRef)?.unlockApp()
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        (viewModel ?: viewModelRef)?.setLockError(msg.toString())
                    }
                }

                override fun onAuthenticationFailed() {
                    (viewModel ?: viewModelRef)?.setLockError("Identidade não reconhecida. Tente novamente.")
                }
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
            vm?.setLockError("Erro ao iniciar a verificação biométrica. Tente novamente.")
        }
    }

    private fun scanQr() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code ->
                val raw = code.rawValue ?: ""
                if (raw.isNotBlank()) {
                    viewModelRef?.linkOperator(raw)
                    speak("Dispositivo vinculado com sucesso")
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "QR scan failed", e)
            }
    }

    private fun speak(text: String, repetitions: Int = 1) {
        com.mattaatta.tts.TtsSpeaker.speak(this, text, repetitions)
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
