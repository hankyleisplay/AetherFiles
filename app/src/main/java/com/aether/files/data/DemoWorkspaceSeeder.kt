package com.aether.files.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.aether.files.util.ZipEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object DemoWorkspaceSeeder {
    suspend fun seedIfEmpty(workspaceRoot: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!workspaceRoot.exists()) {
                workspaceRoot.mkdirs()
            }
            if (!workspaceRoot.exists() || !workspaceRoot.canWrite()) {
                throw IllegalStateException("工作區資料夾不可寫入：${workspaceRoot.absolutePath}")
            }
            if (workspaceRoot.listFiles().orEmpty().isNotEmpty()) return@runCatching

            val welcome = File(workspaceRoot, "歡迎使用 AetherFiles.txt")
            welcome.writeText(
                """
                歡迎使用 AetherFiles v0.1.1！

                這是 Aether 系列的本機優先 Android 檔案管理器。
                • 零網路權限：不連線、不上傳、無廣告、無追蹤
                • 正規權限：採用 Storage Access Framework 與 MediaStore
                • 回收區保護：刪除檔案會先移至回收區保留 30 天，隨時可還原
                • 壓縮與解壓：內建安全的 ZIP 壓縮與解壓縮引擎

                提示：在「瀏覽」或「總覽」頁面點選「授權資料夾」，即可透過系統 SAF 瀏覽手機上的「下載」或自選資料夾。
                """.trimIndent(),
                Charsets.UTF_8
            )

            val notesDir = File(workspaceRoot, "Aether 筆記").apply { mkdirs() }
            File(notesDir, "v0.1.1 功能清單.md").writeText(
                """
                # AetherFiles v0.1.1 核心功能

                1. 檔案瀏覽：資料夾 / 檔案圖示、大小、修改日期與麵包屑導航
                2. 基本操作：開啟、重新命名、複製、移動、刪除（進回收區 30 天）、新增資料夾、多選批次
                3. 分類檢視：圖片、影片、音樂、文件、APK、壓縮檔
                4. 搜尋與排序：名稱即時搜尋；名稱 / 大小 / 日期自然排序與升降序切換
                5. 儲存空間總覽：總容量、已用、可用與各分類佔用比例圖
                6. 檔案預覽：圖片縮圖與全螢幕縮放預覽、文字檔預覽（行號、換行、字體縮放）
                7. 壓縮／解壓縮：ZIP 壓縮、內容預覽與防 ZipSlip 解壓縮
                """.trimIndent(),
                Charsets.UTF_8
            )

            val mediaDir = File(workspaceRoot, "Aether 範例").apply { mkdirs() }
            val bannerFile = File(mediaDir, "aether_banner.png")
            generateSampleBanner(bannerFile)

            val zipFile = File(workspaceRoot, "範例壓縮包.zip")
            FileOutputStream(zipFile).use { fos ->
                ZipEngine.compressFiles(listOf(notesDir), fos)
            }
            Unit
        }
    }

    private fun generateSampleBanner(target: File) {
        val width = 960
        val height = 540
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.rgb(8, 13, 24),
                    Color.rgb(15, 33, 64),
                    Color.rgb(10, 48, 76)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, 34, 211, 238)
        }
        canvas.drawCircle(width * 0.78f, height * 0.25f, 220f, glowPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 22, 34, 60)
        }
        canvas.drawRoundRect(RectF(80f, 120f, 880f, 420f), 36f, 36f, cardPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(110, 56, 189, 248)
        }
        canvas.drawRoundRect(RectF(80f, 120f, 880f, 420f), 36f, 36f, strokePaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(239, 246, 255)
            textSize = 68f
            isFakeBoldText = true
        }
        canvas.drawText("AetherFiles", 140f, 255f, titlePaint)

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(56, 189, 248)
            textSize = 32f
        }
        canvas.drawText("LOCAL-FIRST • PRIVACY • OPEN SOURCE", 140f, 320f, subtitlePaint)

        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 34, 211, 238)
        }
        canvas.drawRoundRect(RectF(140f, 355f, 290f, 370f), 8f, 8f, chipPaint)

        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        bitmap.recycle()
    }
}
