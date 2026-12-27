package com.aether.files.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class TourPage(val icon: ImageVector, val title: String, val body: String)

private val tourPages = listOf(
    TourPage(
        Icons.Rounded.FolderOpen, "歡迎使用 AetherFiles",
        "本機優先、隱私優先、開源的檔案管理器。下方五個分頁：總覽看空間、瀏覽找檔案、分類依類型看、回收區救回誤刪、工具放進階功能。"
    ),
    TourPage(
        Icons.Rounded.BookmarkBorder, "瀏覽頁右上按鈕",
        "書籤＝收藏目前資料夾；終端機圖示＝在此資料夾開內建終端機；雙欄圖示＝平板左右兩欄拖放複製；眼睛＝顯示或隱藏「.」開頭的隱藏檔案。長按任一圖示也會跳出功能名稱。"
    ),
    TourPage(
        Icons.Rounded.VerticalSplit, "瀏覽與操作",
        "點檔案直接預覽或播放，長按進入多選批次操作，右邊「⋮」有複製、移動、壓縮、詳細資訊。搜尋可遞迴子資料夾，並用副檔名與大小篩選。"
    ),
    TourPage(
        Icons.Rounded.Build, "工具頁",
        "已安裝 App 管理與萃取、儲存空間分析、區網傳檔、加密保險箱、內建終端機都在工具頁。Shizuku 服務未啟動時，工具頁與設定都有「開啟 Shizuku」按鈕。"
    ),
    TourPage(
        Icons.Rounded.Lock, "編輯與安全",
        "文字編輯每次存檔自動建立版本紀錄，可在編輯器內預覽還原；保險箱以 AES-256-GCM 加密。更新只從 GitHub 下載並驗證簽章，絕不靜默安裝。"
    ),
    TourPage(
        Icons.Rounded.Terminal, "準備好了",
        "這份導覽之後可在「設定 → 歡迎導覽」重看。祝使用愉快！"
    )
)

/**
 * First-run welcome tour rendered as an in-window overlay (not an AlertDialog
 * window). The scrim/card consume touches via pointerInput instead of
 * clickable so they do not create full-screen clickable semantics nodes
 * that obscure the home screen in the accessibility tree.
 */
@Composable
fun WelcomeTourDialog(onDismiss: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { tourPages.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == tourPages.lastIndex

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) {
                // Consume touches outside the card without a clickable
                // semantics node covering the whole screen.
                detectTapGestures { }
            }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    // Keep card touches from reaching the scrim.
                    detectTapGestures { }
                },
            shape = RoundedCornerShape(28.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("歡迎導覽", style = MaterialTheme.typography.titleLarge)
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth()) { page ->
                    val item = tourPages[page]
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        }
                        Text(item.title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text(
                            item.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tourPages.indices.forEach { index ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (index == pagerState.currentPage) 9.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index == pagerState.currentPage) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isLast) TextButton(onClick = onDismiss) { Text("略過") }
                    Button(onClick = {
                        if (isLast) onDismiss()
                        else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }) { Text(if (isLast) "開始使用" else "下一步") }
                }
            }
        }
    }
}
