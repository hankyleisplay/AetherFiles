package com.aether.files.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.util.PathUtils
import java.io.File

object StorageVolumeManager {
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            val readGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readGranted && writeGranted
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (appIntent.resolveActivity(context.packageManager) != null) {
                return appIntent
            }
            val generalIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            if (generalIntent.resolveActivity(context.packageManager) != null) {
                return generalIntent
            }
        }
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun discoverStorageRoots(
        context: Context,
        hasAllFilesAccess: Boolean = hasAllFilesAccess(context)
    ): List<StorageRoot> {
        if (!hasAllFilesAccess) return emptyList()

        val roots = mutableListOf<StorageRoot>()
        val seenPaths = mutableSetOf<String>()

        // 1. Primary internal storage (/storage/emulated/0)
        val primaryDir = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (primaryDir != null) {
            val canonicalPrimary = runCatching { primaryDir.canonicalPath }.getOrDefault(primaryDir.absolutePath)
            if (seenPaths.add(canonicalPrimary)) {
                roots.add(
                    StorageRoot(
                        id = "volume:primary",
                        label = "內部儲存空間",
                        uri = primaryDir.absolutePath,
                        source = StorageSource.LOCAL_FILE,
                        subtitle = primaryDir.absolutePath,
                        isRemovable = false
                    )
                )
            }
        }

        // 2. Removable SD card / USB storage volumes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                storageManager?.storageVolumes.orEmpty().forEach { volume ->
                    if (volume.isPrimary) return@forEach
                    if (volume.state != Environment.MEDIA_MOUNTED) return@forEach
                    val dir = volume.directory ?: return@forEach
                    val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                    if (!seenPaths.add(canonical)) return@forEach
                    val label = runCatching { volume.getDescription(context) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: "SD 卡"
                    roots.add(
                        StorageRoot(
                            id = "volume:$canonical",
                            label = label,
                            uri = dir.absolutePath,
                            source = StorageSource.LOCAL_FILE,
                            subtitle = "外接儲存裝置 · ${dir.absolutePath}",
                            isRemovable = true
                        )
                    )
                }
            }
        } else {
            // Android 10 (API 29) fallback: derive removable volume root from getExternalFilesDirs
            val suffix = "/Android/data/${context.packageName}/files"
            runCatching {
                context.getExternalFilesDirs(null).orEmpty().drop(1).forEach { appDir ->
                    if (appDir == null) return@forEach
                    val path = appDir.absolutePath
                    if (!path.endsWith(suffix)) return@forEach
                    val volumeRoot = File(path.removeSuffix(suffix))
                    if (!volumeRoot.exists()) return@forEach
                    val canonical = runCatching { volumeRoot.canonicalPath }.getOrDefault(volumeRoot.absolutePath)
                    if (!seenPaths.add(canonical)) return@forEach
                    roots.add(
                        StorageRoot(
                            id = "volume:$canonical",
                            label = "SD 卡",
                            uri = volumeRoot.absolutePath,
                            source = StorageSource.LOCAL_FILE,
                            subtitle = "外接儲存裝置 · ${volumeRoot.absolutePath}",
                            isRemovable = true
                        )
                    )
                }
            }
        }

        return roots
    }

    internal fun localPathForSafUri(context: Context, uri: Uri): File? {
        if (uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val id = if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.getDocumentId(uri)
        } else {
            DocumentsContract.getTreeDocumentId(uri)
        }
        val separator = id.indexOf(':')
        if (separator < 0) return null
        val volumeId = id.substring(0, separator)
        val root = if (volumeId == "primary") {
            Environment.getExternalStorageDirectory()
        } else {
            discoverStorageRoots(context, hasAllFilesAccess = true)
                .firstOrNull { it.isRemovable && File(it.uri).name.equals(volumeId, ignoreCase = true) }
                ?.let { File(it.uri) } ?: return null
        }
        return File(root, id.substring(separator + 1))
    }

    fun buildSafInitialUriForPath(path: String): Uri? {
        val normalized = PathUtils.normalizePath(path)
        val primaryRoot = runCatching {
            PathUtils.normalizePath(Environment.getExternalStorageDirectory().absolutePath)
        }.getOrDefault("/storage/emulated/0")

        val relative = when {
            normalized == primaryRoot -> ""
            normalized.startsWith("$primaryRoot/") -> normalized.removePrefix("$primaryRoot/")
            else -> return null
        }
        return runCatching {
            DocumentsContract.buildDocumentUri(
                EXTERNAL_STORAGE_AUTHORITY,
                "primary:$relative"
            )
        }.getOrNull()
    }
}
