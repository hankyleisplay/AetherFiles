package com.aether.files

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.aether.files.data.MediaStoreScanner
import com.aether.files.data.StorageVolumeManager
import com.aether.files.ui.AetherFilesApp
import com.aether.files.ui.AetherFilesViewModel
import rikka.shizuku.Shizuku

class MainActivity : FragmentActivity() {
    private val viewModel: AetherFilesViewModel by viewModels()

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.onSafTreeGranted(treeUri)
        }
    }

    private val mediaPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onMediaPermissionResult()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onNotificationPermissionResult()
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        viewModel.onShizukuPermissionResult(grantResult == PackageManager.PERMISSION_GRANTED)
    }

    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        viewModel.refreshPrivilegedStatuses()
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        viewModel.refreshPrivilegedStatuses()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        runCatching {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
            Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        }

        setContent {
            BackHandler {
                val handled = viewModel.handleBackPress()
                if (!handled) {
                    finish()
                }
            }

            AetherFilesApp(
                viewModel = viewModel,
                onRequestAllFilesAccess = ::openAllFilesAccessSettings,
                onRequestAuthorizeFolder = { initialUri: Uri? ->
                    openDocumentTreeLauncher.launch(initialUri)
                },
                onRequestMediaPermissions = {
                    mediaPermissionsLauncher.launch(MediaStoreScanner.requiredMediaPermissions())
                },
                onRequestNotificationPermission = ::requestPostNotificationsIfNeeded,
                onTriggerBiometricUnlock = ::launchBiometricPrompt,
                onLaunchIntent = { intent ->
                    runCatching { startActivity(intent) }.isSuccess
                },
                onOpenExternalUrl = { url ->
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    override fun onDestroy() {
        runCatching {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
            Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        }
        super.onDestroy()
    }

    private fun openAllFilesAccessSettings() {
        runCatching {
            startActivity(StorageVolumeManager.buildAllFilesAccessIntent(this))
        }
    }

    private fun requestPostNotificationsIfNeeded(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        return granted
    }

    private fun launchBiometricPrompt(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val manager = BiometricManager.from(this)
        val canAuth = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            onError("此裝置目前無可用的生物辨識，請改用 PIN 碼解鎖")
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解鎖加密保險箱")
            .setSubtitle("請驗證指紋或臉部辨識以開啟保險箱")
            .setNegativeButtonText("改用 PIN 碼")
            .build()
        runCatching { prompt.authenticate(promptInfo) }
            .onFailure { onError("無法啟動生物辨識驗證：${it.message}") }
    }
}
