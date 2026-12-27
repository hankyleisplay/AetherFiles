package com.aether.files.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 影音縮圖：影片抓畫面幀、音訊抓內嵌專輯封面，結果進 LruCache，
 * 捲動回來不重抓；抓不到就維持預設圖示（呼叫端先畫圖示墊底）。
 */
object MediaThumbnailCache {
    private val cache = LruCache<String, Bitmap>(64)

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }

    fun keyFor(item: FileItem): String = "${item.uri}|${item.sizeBytes}|${item.lastModifiedMillis}"

    fun load(context: Context, item: FileItem): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            when (item.source) {
                StorageSource.LOCAL_FILE -> retriever.setDataSource(item.uri)
                else -> retriever.setDataSource(context, Uri.parse(item.uri))
            }
            when (item.category) {
                FileCategory.VIDEOS -> retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                FileCategory.AUDIO -> retriever.embeddedPicture?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}

@Composable
fun MediaThumbnailImage(item: FileItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = remember(item.uri, item.sizeBytes, item.lastModifiedMillis) { MediaThumbnailCache.keyFor(item) }
    var bitmap by remember(key) { mutableStateOf(MediaThumbnailCache.get(key)) }
    LaunchedEffect(key) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) { MediaThumbnailCache.load(context, item) }
            if (loaded != null) {
                MediaThumbnailCache.put(key, loaded)
                bitmap = loaded
            }
        }
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

fun isMediaThumbnailCandidate(item: FileItem): Boolean =
    !item.isDirectory && item.uri.isNotBlank() &&
        (item.category == FileCategory.VIDEOS || item.category == FileCategory.AUDIO) &&
        (item.source == StorageSource.LOCAL_FILE || item.source == StorageSource.MEDIA_STORE ||
            item.source == StorageSource.SAF_DOCUMENT)

fun localFileOrNull(item: FileItem): File? =
    if (item.source == StorageSource.LOCAL_FILE) File(item.uri) else null
