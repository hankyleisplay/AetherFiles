package com.aether.files.ui.dialogs

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aether.files.ui.PdfViewerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PdfViewerDialog(
    state: PdfViewerUiState,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit
) {
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageJumpText by remember { mutableStateOf("1") }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val rendererHolder = remember(state.localFile) {
        val f = state.localFile ?: return@remember null
        runCatching {
            val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pfd to renderer
        }.onFailure { renderError = it.message ?: "無法開啟 PDF 檔案" }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        pageCount = rendererHolder?.second?.pageCount ?: 0
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    LaunchedEffect(rendererHolder, currentPage) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        if (currentPage !in 0 until renderer.pageCount) return@LaunchedEffect
        scale = 1f
        offset = Offset.Zero
        pageJumpText = "${currentPage + 1}"
        renderedBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val page = renderer.openPage(currentPage)
                try {
                    val bmp = Bitmap.createBitmap(
                        (page.width * 2).coerceAtMost(2400),
                        (page.height * 2).coerceAtMost(3200),
                        Bitmap.Config.ARGB_8888
                    )
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                } finally {
                    page.close()
                }
            }.getOrNull()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "關閉") }
                        Column(Modifier.weight(1f)) {
                            Text(state.item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (pageCount > 0) {
                                Text("第 ${currentPage + 1} / $pageCount 頁", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.Rounded.OpenInNew, "其他 App 開啟", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF0E1422))
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 4f)
                                scale = next
                                offset = if (next > 1f) Offset(offset.x + pan.x, offset.y + pan.y) else Offset.Zero
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        state.isLoading -> CircularProgressIndicator()
                        state.errorMessage != null || renderError != null -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(state.errorMessage ?: renderError ?: "PDF 開啟失敗", color = Color.White)
                                OutlinedButton(onClick = onOpenExternal) { Text("改用其他 App 開啟") }
                            }
                        }
                        renderedBitmap != null -> {
                            Image(
                                bitmap = renderedBitmap!!.asImageBitmap(),
                                contentDescription = "PDF Page ${currentPage + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                            )
                        }
                    }
                }

                if (pageCount > 0) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { currentPage = (currentPage - 1).coerceAtLeast(0) },
                                enabled = currentPage > 0
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, "上一頁")
                            }
                            OutlinedTextField(
                                value = pageJumpText,
                                onValueChange = { raw ->
                                    pageJumpText = raw.filter { it.isDigit() }
                                    val num = pageJumpText.toIntOrNull()
                                    if (num != null && num in 1..pageCount) {
                                        currentPage = num - 1
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.width(68.dp)
                            )
                            Text("  / $pageCount", style = MaterialTheme.typography.bodyMedium)
                            IconButton(
                                onClick = { currentPage = (currentPage + 1).coerceAtMost(pageCount - 1) },
                                enabled = currentPage < pageCount - 1
                            ) {
                                Icon(Icons.Rounded.ChevronRight, "下一頁")
                            }
                        }
                    }
                }
            }
        }
    }
}
