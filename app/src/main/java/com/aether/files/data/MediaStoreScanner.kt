package com.aether.files.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import com.aether.files.util.FileClassifier

object MediaStoreScanner {
    fun requiredMediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasMediaReadPermission(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val hasVisualFull = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) == PackageManager.PERMISSION_GRANTED
                val hasVisualPartial = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
                val hasVideo = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED
                val hasAudio = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasVisualFull || hasVisualPartial || hasVideo || hasAudio
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                requiredMediaPermissions().any { perm ->
                    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
                }
            }
            else -> {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun scanAllCategories(context: Context): Map<FileCategory, List<FileItem>> {
        val result = FileCategory.browsableCategories.associateWith { mutableListOf<FileItem>() }
        if (!hasMediaReadPermission(context)) {
            return result
        }

        queryMediaCollection(
            context = context,
            collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            forcedCategory = FileCategory.IMAGES,
            bucket = result.getValue(FileCategory.IMAGES)
        )
        queryMediaCollection(
            context = context,
            collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            forcedCategory = FileCategory.VIDEOS,
            bucket = result.getValue(FileCategory.VIDEOS)
        )
        queryMediaCollection(
            context = context,
            collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            forcedCategory = FileCategory.AUDIO,
            bucket = result.getValue(FileCategory.AUDIO)
        )
        queryNonMediaFiles(context, result)

        return result
    }

    private fun queryMediaCollection(
        context: Context,
        collectionUri: Uri,
        forcedCategory: FileCategory,
        bucket: MutableList<FileItem>
    ) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val relPathCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val dateModMillis = cursor.getLong(dateCol).coerceAtLeast(0L) * 1000L
                    val mime = cursor.getString(mimeCol) ?: FileClassifier.mimeTypeFor(name)
                    val relPath = cursor.getString(relPathCol).orEmpty().trimEnd('/')
                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    val displayPath = if (relPath.isNotEmpty()) "$relPath/$name" else name

                    bucket.add(
                        FileItem(
                            id = "ms:$forcedCategory:$id",
                            name = name,
                            uri = contentUri.toString(),
                            parentUri = collectionUri.toString(),
                            displayPath = displayPath,
                            isDirectory = false,
                            sizeBytes = size,
                            lastModifiedMillis = dateModMillis,
                            mimeType = mime,
                            category = forcedCategory,
                            source = StorageSource.MEDIA_STORE
                        )
                    )
                }
            }
        }
    }

    private fun queryNonMediaFiles(
        context: Context,
        buckets: Map<FileCategory, MutableList<FileItem>>
    ) {
        val collectionUri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.RELATIVE_PATH
        )
        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                "${MediaStore.Files.FileColumns.SIZE} > 0",
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val relPathCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol)
                    val category = FileClassifier.classify(name, mime, isDirectory = false)
                    if (category != FileCategory.DOCUMENTS &&
                        category != FileCategory.APK &&
                        category != FileCategory.ARCHIVES
                    ) {
                        continue
                    }
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val dateModMillis = cursor.getLong(dateCol).coerceAtLeast(0L) * 1000L
                    val relPath = cursor.getString(relPathCol).orEmpty().trimEnd('/')
                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    val displayPath = if (relPath.isNotEmpty()) "$relPath/$name" else name

                    buckets.getValue(category).add(
                        FileItem(
                            id = "ms:file:$id",
                            name = name,
                            uri = contentUri.toString(),
                            parentUri = collectionUri.toString(),
                            displayPath = displayPath,
                            isDirectory = false,
                            sizeBytes = size,
                            lastModifiedMillis = dateModMillis,
                            mimeType = mime ?: FileClassifier.mimeTypeFor(name),
                            category = category,
                            source = StorageSource.MEDIA_STORE
                        )
                    )
                }
            }
        }
    }
}
