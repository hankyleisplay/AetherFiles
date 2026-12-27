package com.aether.files.util

import com.aether.files.model.FileCategory

object FileClassifier {
    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
        "avif", "svg", "ico", "raw", "dng", "tif", "tiff"
    )
    private val previewableImageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif"
    )
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "m4v", "flv", "wmv", "3gp", "ts", "m2ts"
    )
    private val audioExtensions = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "wma", "alac", "aiff", "mid", "midi"
    )
    private val apkExtensions = setOf("apk", "apks", "xapk", "apkm")
    private val supportedArchiveExtensions = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "7z"
    )
    private val archiveExtensions = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "tbz2", "lz4", "zst"
    )
    private val documentExtensions = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "markdown",
        "csv", "rtf", "odt", "ods", "odp", "epub", "json", "xml", "yaml", "yml",
        "toml", "html", "htm", "log", "kt", "kts", "java", "py", "js", "jsx", "ts",
        "tsx", "css", "c", "cpp", "h", "hpp", "rs", "go", "sh", "ini", "cfg",
        "properties", "sql", "gradle"
    )
    private val previewableTextExtensions = setOf(
        "txt", "md", "markdown", "csv", "json", "xml", "yaml", "yml", "toml",
        "html", "htm", "log", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx",
        "css", "c", "cpp", "h", "hpp", "rs", "go", "sh", "ini", "cfg",
        "properties", "sql", "gradle", "env", "gitignore"
    )

    private val archiveMimeTypes = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-tar",
        "application/gzip",
        "application/x-gzip",
        "application/x-bzip2",
        "application/x-xz",
        "application/zstd"
    )

    private val documentMimeTypes = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text",
        "application/vnd.oasis.opendocument.spreadsheet",
        "application/vnd.oasis.opendocument.presentation",
        "application/epub+zip",
        "application/rtf",
        "application/json",
        "application/xml",
        "application/x-yaml"
    )

    fun extensionOf(fileName: String): String {
        val cleanName = fileName.substringAfterLast('/').substringAfterLast('\\')
        val lastDot = cleanName.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == cleanName.lastIndex) {
            return ""
        }
        return cleanName.substring(lastDot + 1).lowercase()
    }

    fun classify(
        fileName: String,
        mimeType: String? = null,
        isDirectory: Boolean = false
    ): FileCategory {
        if (isDirectory) return FileCategory.OTHER

        val ext = extensionOf(fileName)
        when {
            ext in apkExtensions -> return FileCategory.APK
            ext in imageExtensions -> return FileCategory.IMAGES
            ext in videoExtensions -> return FileCategory.VIDEOS
            ext in audioExtensions -> return FileCategory.AUDIO
            ext in archiveExtensions -> return FileCategory.ARCHIVES
            ext in documentExtensions -> return FileCategory.DOCUMENTS
        }

        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            normalizedMime == "application/vnd.android.package-archive" -> FileCategory.APK
            normalizedMime.startsWith("image/") -> FileCategory.IMAGES
            normalizedMime.startsWith("video/") -> FileCategory.VIDEOS
            normalizedMime.startsWith("audio/") -> FileCategory.AUDIO
            normalizedMime in archiveMimeTypes -> FileCategory.ARCHIVES
            normalizedMime.startsWith("text/") || normalizedMime in documentMimeTypes -> FileCategory.DOCUMENTS
            else -> FileCategory.OTHER
        }
    }

    fun mimeTypeFor(fileName: String): String {
        return when (extensionOf(fileName)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "avif" -> "image/avif"
            "svg" -> "image/svg+xml"
            "ico" -> "image/x-icon"
            "tif", "tiff" -> "image/tiff"
            "dng", "raw" -> "image/x-adobe-dng"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "wmv" -> "video/x-ms-wmv"
            "3gp" -> "video/3gpp"
            "ts", "m2ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "m4a" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "wma" -> "audio/x-ms-wma"
            "aiff" -> "audio/aiff"
            "mid", "midi" -> "audio/midi"
            "apk", "apks", "xapk", "apkm" -> "application/vnd.android.package-archive"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "bz2", "tbz2" -> "application/x-bzip2"
            "xz" -> "application/x-xz"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "epub" -> "application/epub+zip"
            "rtf" -> "application/rtf"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "csv" -> "text/csv"
            "html", "htm" -> "text/html"
            "md", "markdown" -> "text/markdown"
            "txt", "log", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx",
            "css", "c", "cpp", "h", "hpp", "rs", "go", "sh", "ini", "cfg",
            "properties", "yaml", "yml", "toml", "sql", "gradle" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    fun isPreviewableImage(fileName: String, mimeType: String? = null): Boolean {
        val ext = extensionOf(fileName)
        if (ext in previewableImageExtensions) return true
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalizedMime in setOf(
            "image/jpeg", "image/jpg", "image/png", "image/gif",
            "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif"
        )
    }

    fun isPreviewableText(fileName: String, mimeType: String? = null): Boolean {
        val ext = extensionOf(fileName)
        if (ext in previewableTextExtensions) return true
        val baseName = fileName.substringAfterLast('/').substringAfterLast('\\').lowercase()
        if (baseName in setOf("readme", "license", "makefile", "dockerfile", ".gitignore")) return true
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalizedMime.startsWith("text/") ||
            normalizedMime in setOf("application/json", "application/xml", "application/x-yaml")
    }

    fun isZipArchive(fileName: String, mimeType: String? = null): Boolean {
        val ext = extensionOf(fileName)
        if (ext == "zip") return true
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalizedMime in setOf("application/zip", "application/x-zip-compressed")
    }

    fun isApkOrSplitContainer(fileName: String): Boolean {
        return extensionOf(fileName) in apkExtensions
    }

    fun isSplitApkContainer(fileName: String): Boolean {
        return extensionOf(fileName) in setOf("apks", "xapk", "apkm")
    }

    fun isPdf(fileName: String, mimeType: String? = null): Boolean {
        if (extensionOf(fileName) == "pdf") return true
        return mimeType?.substringBefore(';')?.trim()?.lowercase() == "application/pdf"
    }

    fun isVideo(fileName: String, mimeType: String? = null): Boolean {
        if (extensionOf(fileName) in videoExtensions) return true
        return mimeType?.substringBefore(';')?.trim()?.lowercase()?.startsWith("video/") == true
    }

    fun isAudio(fileName: String, mimeType: String? = null): Boolean {
        if (extensionOf(fileName) in audioExtensions) return true
        return mimeType?.substringBefore(';')?.trim()?.lowercase()?.startsWith("audio/") == true
    }

    fun isSupportedArchive(fileName: String, mimeType: String? = null): Boolean {
        val lower = fileName.lowercase()
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz")) {
            return true
        }
        val ext = extensionOf(fileName)
        if (ext in supportedArchiveExtensions) return true
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalizedMime in setOf(
            "application/zip", "application/x-zip-compressed",
            "application/x-tar", "application/gzip", "application/x-gzip",
            "application/x-bzip2", "application/x-xz", "application/x-7z-compressed"
        )
    }

    fun isRarArchive(fileName: String, mimeType: String? = null): Boolean {
        if (extensionOf(fileName) == "rar") return true
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalizedMime in setOf("application/vnd.rar", "application/x-rar-compressed")
    }
}
