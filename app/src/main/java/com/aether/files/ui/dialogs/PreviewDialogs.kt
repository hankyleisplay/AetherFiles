package com.aether.files.ui.dialogs

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import com.aether.files.ui.TextPreviewUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils
import java.io.File

@Composable
fun ImagePreviewDialog(
    item: FileItem,
    siblings: List<FileItem> = listOf(item),
    onDismiss: () -> Unit,
    onOpenSystem: (FileItem) -> Unit
) {
    val pages = if (siblings.isEmpty()) listOf(item) else siblings
    val initialPage = pages.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pages.size })
    val activeItem = pages.getOrElse(pagerState.currentPage) { item }
    val context = LocalContext.current
    val gifImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF04070E))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                val pageItem = pages[pageIdx]
                var scale by remember(pageItem.id) { mutableFloatStateOf(1f) }
                var offset by remember(pageItem.id) { mutableStateOf(Offset.Zero) }
                val model: Any = if (pageItem.source == StorageSource.LOCAL_FILE) File(pageItem.uri) else pageItem.uri

                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(model)
                        .crossfade(true)
                        .build(),
                    imageLoader = gifImageLoader,
                    contentDescription = pageItem.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageItem.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(pageItem.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (zoom != 1f || scale > 1f) {
                                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                                    scale = newScale
                                    offset = if (newScale > 1f) {
                                        Offset(offset.x + pan.x, offset.y + pan.y)
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
            }

            // Top overlay bar
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                color = Color(0xB3080D18)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "關閉預覽",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeItem.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val countLabel = if (pages.size > 1) "${pagerState.currentPage + 1}/${pages.size} · " else ""
                        Text(
                            text = "$countLabel${FormatUtils.formatFileSize(activeItem.sizeBytes)} · ${FormatUtils.formatDateTime(activeItem.lastModifiedMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    IconButton(onClick = { onOpenSystem(activeItem) }) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "以系統 App 開啟",
                            tint = Color(0xFF22D3EE)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TextPreviewDialog(
    state: TextPreviewUiState,
    onDismiss: () -> Unit,
    onOpenSystem: () -> Unit,
    onCopiedMessage: () -> Unit
) {
    var wrapLines by remember { mutableStateOf(true) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var fontSizeSp by remember { mutableFloatStateOf(13f) }
    val clipboard = LocalClipboardManager.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "關閉預覽")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.item.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildString {
                                append(FormatUtils.formatFileSize(state.item.sizeBytes))
                                state.content?.let { append(" · ${it.lineCount} 行") }
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showLineNumbers = !showLineNumbers }) {
                            Icon(
                                Icons.Rounded.FormatListNumbered,
                                contentDescription = "切換行號",
                                tint = if (showLineNumbers) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { wrapLines = !wrapLines }) {
                            Icon(
                                Icons.Rounded.WrapText,
                                contentDescription = "切換自動換行",
                                tint = if (wrapLines) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(10f) }) {
                            Icon(Icons.Rounded.TextDecrease, contentDescription = "縮小字體")
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(22f) }) {
                            Icon(Icons.Rounded.TextIncrease, contentDescription = "放大字體")
                        }
                        state.content?.let { content ->
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(content.text))
                                    onCopiedMessage()
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "複製全部")
                            }
                        }
                        IconButton(onClick = onOpenSystem) {
                            Icon(
                                Icons.Rounded.OpenInNew,
                                contentDescription = "以系統 App 開啟",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.errorMessage != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.errorMessage,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    state.content != null -> {
                        if (state.content.isTruncated) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = AetherTheme.colors.warningSoftBg
                            ) {
                                Text(
                                    text = "檔案超過 512 KB，僅顯示前段預覽內容；請點選右上角以系統 App 開啟完整檔案。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AetherTheme.colors.warningColor,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                        val vScroll = rememberScrollState()
                        val hScroll = rememberScrollState()
                        val lines = remember(state.content.text) { state.content.text.split('\n') }

                        val textModifier = if (wrapLines) {
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll)
                                .padding(12.dp)
                        } else {
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll)
                                .horizontalScroll(hScroll)
                                .padding(12.dp)
                        }

                        Column(modifier = textModifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            lines.forEachIndexed { idx, line ->
                                Row(verticalAlignment = Alignment.Top) {
                                    if (showLineNumbers) {
                                        Text(
                                            text = "${idx + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = fontSizeSp.sp,
                                            lineHeight = (fontSizeSp * 1.45f).sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.width(36.dp)
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                    }
                                    Text(
                                        text = line,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * 1.45f).sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        softWrap = wrapLines
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
