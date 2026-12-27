package com.aether.files

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.aether.files.data.MediaStoreScanner
import com.aether.files.data.StorageVolumeManager
import com.aether.files.ui.AetherFilesApp
import com.aether.files.ui.AetherFilesViewModel

class MainActivity : ComponentActivity() {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    private fun openAllFilesAccessSettings() {
        runCatching {
            startActivity(StorageVolumeManager.buildAllFilesAccessIntent(this))
        }
    }
}
