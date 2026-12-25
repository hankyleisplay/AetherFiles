package com.aether.files.model

enum class SortField(val labelZh: String) {
    NAME("名稱"),
    SIZE("大小"),
    DATE("日期")
}

enum class SortOrder(val labelZh: String) {
    ASCENDING("升序"),
    DESCENDING("降序");

    fun toggled(): SortOrder = if (this == ASCENDING) DESCENDING else ASCENDING
}

data class SortConfig(
    val field: SortField = SortField.NAME,
    val order: SortOrder = SortOrder.ASCENDING
)

enum class ViewMode {
    LIST,
    GRID
}
