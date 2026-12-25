package com.aether.files.model

enum class FileCategory(val labelZh: String) {
    IMAGES("圖片"),
    VIDEOS("影片"),
    AUDIO("音樂"),
    DOCUMENTS("文件"),
    APK("APK"),
    ARCHIVES("壓縮檔"),
    OTHER("其他");

    companion object {
        val browsableCategories: List<FileCategory> = listOf(
            IMAGES,
            VIDEOS,
            AUDIO,
            DOCUMENTS,
            APK,
            ARCHIVES
        )
    }
}
