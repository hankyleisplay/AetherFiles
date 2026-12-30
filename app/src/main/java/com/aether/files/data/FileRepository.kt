package com.aether.files.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.aether.files.archive.ArchiveEngine
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.OperationType
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.TrashEntry
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.PrivilegedFileSystem
import com.aether.files.util.ConflictAction
import com.aether.files.util.ConflictDecision
import com.aether.files.util.ConflictResolver
import com.aether.files.util.FileClassifier
import com.aether.files.util.PathUtils
import com.aether.files.util.TextEncodingUtils
import com.aether.files.util.ZipEngine
import com.aether.files.util.ZipEntryInfo
import com.aether.files.util.ZipInputEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

data class TextPreviewContent(
    val text: String,
    val isTruncated: Boolean,
    val totalSizeBytes: Long,
    val lineCount: Int,
    val charsetName: String = "UTF-8",
    val charset: Charset = Charsets.UTF_8,
    val hasBom: Boolean = false
)

data class DirectoryListResult(
    val items: List<FileItem>,
    val restriction: DirectoryRestriction? = null,
    val isUnreadable: Boolean = false,
    val errorMessage: String? = null
)

open class FileRepository(
    private val context: Context,
    val trashRepository: TrashRepository = TrashRepository(resolveDefaultTrashDir(context)),
    var privilegedFileSystem: PrivilegedFileSystem? = null
) {
    private val bufferSize = 64 * 1024

    companion object {
        private const val MAX_SCAN_FILES = 25_000

        fun resolveDefaultTrashDir(context: Context): File {
            val trashDir = runCatching { File(context.filesDir, "aether_trash") }
                .getOrElse { File(context.cacheDir, "aether_trash") }
            runCatching {
                if (!trashDir.exists()) trashDir.mkdirs()
            }
            return trashDir
        }
    }

    open fun resolveFallbackOutputDir(folderName: String): File {
        val target = if (StorageVolumeManager.hasAllFilesAccess(context)) {
            runCatching {
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "AetherFiles/$folderName"
                )
            }.getOrElse { File(context.filesDir, folderName) }
        } else {
            runCatching { File(context.filesDir, folderName) }
                .getOrElse { File(context.cacheDir, folderName) }
        }
        runCatching {
            if (!target.exists()) target.mkdirs()
        }
        return target
    }

    open suspend fun listDirectoryDetailed(
        parentUri: String,
        source: StorageSource,
        parentDisplayPath: String
    ): DirectoryListResult = withContext(Dispatchers.IO) {
        when (source) {
            StorageSource.LOCAL_FILE -> listLocalDirectoryDetailed(File(parentUri), parentDisplayPath)
            StorageSource.SAF_DOCUMENT -> DirectoryListResult(
                items = listSafDirectory(Uri.parse(parentUri), parentDisplayPath)
            )
            StorageSource.MEDIA_STORE -> DirectoryListResult(items = emptyList())
            StorageSource.SHIZUKU, StorageSource.ROOT -> listPrivilegedDirectoryDetailed(
                parentUri = parentUri,
                source = source,
                includeHidden = true
            )
        }
    }

    open suspend fun listDirectoryDetailed(
        parentUri: String,
        source: StorageSource,
        parentDisplayPath: String,
        includeHidden: Boolean
    ): DirectoryListResult {
        return if (source == StorageSource.SHIZUKU || source == StorageSource.ROOT) {
            withContext(Dispatchers.IO) {
                listPrivilegedDirectoryDetailed(parentUri, source, includeHidden)
            }
        } else {
            listDirectoryDetailed(parentUri, source, parentDisplayPath)
        }
    }

    private suspend fun listPrivilegedDirectoryDetailed(
        parentUri: String,
        source: StorageSource,
        includeHidden: Boolean
    ): DirectoryListResult {
        val pfs = privilegedFileSystem
            ?: return DirectoryListResult(
                items = emptyList(),
                isUnreadable = true,
                errorMessage = "特權檔案系統尚未初始化"
            )
        val mode = if (source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
        return pfs.listDirectory(parentUri, mode, includeHidden).fold(
            onSuccess = { DirectoryListResult(items = it) },
            onFailure = { err ->
                DirectoryListResult(
                    items = emptyList(),
                    isUnreadable = true,
                    errorMessage = err.message ?: "無權限讀取此目錄"
                )
            }
        )
    }

    open suspend fun listDirectory(
        parentUri: String,
        source: StorageSource,
        parentDisplayPath: String
    ): List<FileItem> = listDirectoryDetailed(parentUri, source, parentDisplayPath).items

    private fun listLocalDirectoryDetailed(dir: File, parentDisplayPath: String): DirectoryListResult {
        val restriction = PathUtils.detectDirectoryRestriction(
            path = dir.absolutePath,
            ownPackageName = context.packageName,
            isAndroid11OrHigher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        )
        val rawFiles = runCatching { dir.listFiles() }.getOrNull()
        if (rawFiles == null) {
            return DirectoryListResult(
                items = emptyList(),
                restriction = restriction,
                isUnreadable = true
            )
        }
        val items = rawFiles.map { file ->
            val isDir = file.isDirectory
            val mime = if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else FileClassifier.mimeTypeFor(file.name)
            FileItem(
                id = "local:${file.absolutePath}",
                name = file.name,
                uri = file.absolutePath,
                parentUri = dir.absolutePath,
                displayPath = "$parentDisplayPath/${file.name}",
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else file.length().coerceAtLeast(0L),
                lastModifiedMillis = file.lastModified().coerceAtLeast(0L),
                mimeType = mime,
                category = FileClassifier.classify(file.name, mime, isDir),
                source = StorageSource.LOCAL_FILE,
                childCount = if (isDir) runCatching { file.listFiles()?.size }.getOrNull() else null
            )
        }
        return DirectoryListResult(
            items = items,
            restriction = restriction,
            isUnreadable = false
        )
    }

    private fun listSafDirectory(treeOrDocUri: Uri, parentDisplayPath: String): List<FileItem> =
        runCatching { readSafDirectory(treeOrDocUri, parentDisplayPath) }.getOrDefault(emptyList())

    private fun readSafDirectory(treeOrDocUri: Uri, parentDisplayPath: String): List<FileItem> {
        val resolver = context.contentResolver
        val docId = when {
            DocumentsContract.isDocumentUri(context, treeOrDocUri) ->
                DocumentsContract.getDocumentId(treeOrDocUri)
            else -> DocumentsContract.getTreeDocumentId(treeOrDocUri)
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeOrDocUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val result = mutableListOf<FileItem>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
                val childId = cursor.getString(idCol) ?: error("無法讀取授權資料夾中的項目 ID")
                val name = cursor.getString(nameCol) ?: error("無法讀取授權資料夾中的項目名稱")
                val mime = cursor.getString(mimeCol) ?: FileClassifier.mimeTypeFor(name)
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val size = if (cursor.isNull(sizeCol)) 0L else cursor.getLong(sizeCol).coerceAtLeast(0L)
                val modified = if (cursor.isNull(modCol)) 0L else cursor.getLong(modCol).coerceAtLeast(0L)
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeOrDocUri, childId)

                result.add(
                    FileItem(
                        id = "saf:$childUri",
                        name = name,
                        uri = childUri.toString(),
                        parentUri = treeOrDocUri.toString(),
                        displayPath = "$parentDisplayPath/$name",
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModifiedMillis = modified,
                        mimeType = mime,
                        category = FileClassifier.classify(name, mime, isDir),
                        source = StorageSource.SAF_DOCUMENT
                    )
                )
            }
        } ?: error("無法讀取授權資料夾")
        return result
    }

    open suspend fun createFolder(
        parentUri: String,
        source: StorageSource,
        folderName: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = folderName.trim()
        val error = PathUtils.validateFileName(trimmed)
        if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

        runCatching {
            when (source) {
                StorageSource.LOCAL_FILE -> {
                    val parent = File(parentUri)
                    val existing = parent.list().orEmpty().toSet()
                    if (existing.any { it.equals(trimmed, ignoreCase = true) }) {
                        throw IllegalStateException("資料夾「$trimmed」已存在")
                    }
                    val target = File(parent, trimmed)
                    if (!target.mkdirs()) {
                        throw IllegalStateException("無法建立資料夾「$trimmed」")
                    }
                    FileItem(
                        id = "local:${target.absolutePath}",
                        name = target.name,
                        uri = target.absolutePath,
                        parentUri = parent.absolutePath,
                        displayPath = target.name,
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModifiedMillis = target.lastModified(),
                        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                        category = FileCategory.OTHER,
                        source = StorageSource.LOCAL_FILE,
                        childCount = 0
                    )
                }
                StorageSource.SAF_DOCUMENT -> {
                    val parentDoc = toDocumentFile(Uri.parse(parentUri))
                        ?: throw IllegalStateException("無法存取目標資料夾")
                    if (parentDoc.findFile(trimmed) != null) {
                        throw IllegalStateException("資料夾「$trimmed」已存在")
                    }
                    val created = parentDoc.createDirectory(trimmed)
                        ?: throw IllegalStateException("無法在授權資料夾中建立「$trimmed」")
                    FileItem(
                        id = "saf:${created.uri}",
                        name = created.name ?: trimmed,
                        uri = created.uri.toString(),
                        parentUri = parentUri,
                        displayPath = created.name ?: trimmed,
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModifiedMillis = created.lastModified(),
                        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                        category = FileCategory.OTHER,
                        source = StorageSource.SAF_DOCUMENT
                    )
                }
                StorageSource.SHIZUKU, StorageSource.ROOT -> {
                    val pfs = privilegedFileSystem ?: throw IllegalStateException("特權檔案系統尚未初始化")
                    val mode = if (source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                    pfs.createDirectory(parentUri, trimmed, mode).getOrThrow()
                    val fullPath = if (parentUri == "/") "/$trimmed" else "$parentUri/$trimmed"
                    FileItem(
                        id = "${source.name}:$fullPath",
                        name = trimmed,
                        uri = fullPath,
                        parentUri = parentUri,
                        displayPath = fullPath,
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModifiedMillis = System.currentTimeMillis(),
                        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                        category = FileCategory.OTHER,
                        source = source
                    )
                }
                StorageSource.MEDIA_STORE -> throw UnsupportedOperationException("無法在分類檢視中新增資料夾")
            }
        }
    }

    open suspend fun createFile(
        parentUri: String,
        source: StorageSource,
        fileName: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = fileName.trim()
        val error = PathUtils.validateFileName(trimmed)
        if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

        runCatching {
            when (source) {
                StorageSource.LOCAL_FILE -> {
                    val parent = File(parentUri)
                    val target = File(parent, trimmed)
                    if (target.exists()) throw IllegalStateException("檔案「$trimmed」已存在")
                    if (!target.createNewFile()) throw IllegalStateException("無法建立檔案「$trimmed」")
                    val mime = FileClassifier.mimeTypeFor(trimmed)
                    FileItem(
                        id = "local:${target.absolutePath}",
                        name = target.name,
                        uri = target.absolutePath,
                        parentUri = parent.absolutePath,
                        displayPath = target.name,
                        isDirectory = false,
                        sizeBytes = 0L,
                        lastModifiedMillis = target.lastModified(),
                        mimeType = mime,
                        category = FileClassifier.classify(target.name, mime, false),
                        source = StorageSource.LOCAL_FILE
                    )
                }
                StorageSource.SAF_DOCUMENT -> {
                    val parentDoc = toDocumentFile(Uri.parse(parentUri))
                        ?: throw IllegalStateException("無法存取目標資料夾")
                    if (parentDoc.findFile(trimmed) != null) throw IllegalStateException("檔案「$trimmed」已存在")
                    val mime = FileClassifier.mimeTypeFor(trimmed)
                    val created = parentDoc.createFile(mime, trimmed)
                        ?: throw IllegalStateException("無法在授權資料夾建立「$trimmed」")
                    FileItem(
                        id = "saf:${created.uri}",
                        name = created.name ?: trimmed,
                        uri = created.uri.toString(),
                        parentUri = parentUri,
                        displayPath = created.name ?: trimmed,
                        isDirectory = false,
                        sizeBytes = 0L,
                        lastModifiedMillis = created.lastModified(),
                        mimeType = mime,
                        category = FileClassifier.classify(trimmed, mime, false),
                        source = StorageSource.SAF_DOCUMENT
                    )
                }
                StorageSource.SHIZUKU, StorageSource.ROOT -> {
                    val pfs = privilegedFileSystem ?: throw IllegalStateException("特權檔案系統尚未初始化")
                    val mode = if (source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                    pfs.createFile(parentUri, trimmed, mode).getOrThrow()
                    val fullPath = if (parentUri == "/") "/$trimmed" else "$parentUri/$trimmed"
                    val mime = FileClassifier.mimeTypeFor(trimmed)
                    FileItem(
                        id = "${source.name}:$fullPath",
                        name = trimmed,
                        uri = fullPath,
                        parentUri = parentUri,
                        displayPath = fullPath,
                        isDirectory = false,
                        sizeBytes = 0L,
                        lastModifiedMillis = System.currentTimeMillis(),
                        mimeType = mime,
                        category = FileClassifier.classify(trimmed, mime, false),
                        source = source
                    )
                }
                StorageSource.MEDIA_STORE -> throw UnsupportedOperationException("無法在分類檢視中新增檔案")
            }
        }
    }

    open suspend fun renameItem(item: FileItem, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val trimmed = newName.trim()
            val validationError = PathUtils.validateFileName(trimmed)
            if (validationError != null) {
                return@withContext Result.failure(IllegalArgumentException(validationError))
            }
            if (trimmed == item.name) return@withContext Result.success(Unit)

            runCatching {
                when (item.source) {
                    StorageSource.LOCAL_FILE -> {
                        val src = File(item.uri)
                        val dest = File(src.parentFile, trimmed)
                        val siblingExists = src.parentFile?.list().orEmpty().any {
                            it.equals(trimmed, ignoreCase = true) && !it.equals(item.name, ignoreCase = true)
                        }
                        if (siblingExists) {
                            throw IllegalStateException("名稱「$trimmed」已存在")
                        }
                        if (!src.renameTo(dest)) {
                            throw IllegalStateException("重新命名失敗")
                        }
                    }
                    StorageSource.SAF_DOCUMENT -> {
                        val doc = toDocumentFile(Uri.parse(item.uri))
                            ?: throw IllegalStateException("無法讀取目標項目")
                        val renamed = doc.renameTo(trimmed)
                        if (!renamed) {
                            throw IllegalStateException("系統拒絕重新命名此項目")
                        }
                    }
                    StorageSource.SHIZUKU, StorageSource.ROOT -> {
                        val pfs = privilegedFileSystem ?: throw IllegalStateException("特權檔案系統尚未初始化")
                        val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                        pfs.rename(item.uri, trimmed, mode).getOrThrow()
                    }
                    StorageSource.MEDIA_STORE -> {
                        throw UnsupportedOperationException("請先在「瀏覽」頁面授權資料夾後再重新命名")
                    }
                }
            }
        }

    open suspend fun copyOrMoveItems(
        items: List<FileItem>,
        destParentUri: String,
        destSource: StorageSource,
        isMove: Boolean,
        onProgress: (OperationProgress) -> Unit
    ): Result<Int> = copyOrMoveItemsWithConflictPolicy(
        items = items,
        destParentUri = destParentUri,
        destSource = destSource,
        isMove = isMove,
        onProgress = onProgress,
        onConflict = { ConflictDecision(ConflictAction.KEEP_BOTH, applyToAll = true) }
    )

    open suspend fun copyOrMoveItemsWithConflictPolicy(
        items: List<FileItem>,
        destParentUri: String,
        destSource: StorageSource,
        isMove: Boolean,
        onProgress: (OperationProgress) -> Unit,
        onItemHandled: (FileItem) -> Unit = {},
        onConflict: suspend (itemName: String) -> ConflictDecision
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (destSource == StorageSource.MEDIA_STORE) {
            return@withContext Result.failure(UnsupportedOperationException("不支援貼上至分類檢視"))
        }

        val opType = if (isMove) OperationType.MOVE else OperationType.COPY
        val total = items.size
        var completed = 0
        var copiedOrMoved = 0
        var applyAllAction: ConflictAction? = null

        runCatching {
            val destinationItems = if (destSource == StorageSource.SAF_DOCUMENT) {
                readSafDirectory(Uri.parse(destParentUri), "")
            } else {
                val listing = listDirectoryDetailed(destParentUri, destSource, "", includeHidden = true)
                check(!listing.isUnreadable) { "無法讀取目標資料夾" }
                listing.items
            }
            val existingNames = destinationItems.map { it.name }.toMutableSet()

            for (item in items) {
                currentCoroutineContext().ensureActive()
                check(item.name.isNotBlank() && item.name !in setOf(".", "..") && '/' !in item.name) {
                    "來源項目名稱無效"
                }
                val sourcePath = storagePath(item.uri, item.source)?.canonicalFile
                val destParentPath = storagePath(destParentUri, destSource)?.canonicalFile
                if (sourcePath != null && destParentPath != null && item.isDirectory) {
                    check(!PathUtils.isSameOrDescendantPath(sourcePath.path, destParentPath.path)) {
                        "不能將資料夾「${item.name}」複製或移動到自己內部"
                    }
                }

                onProgress(OperationProgress(opType, item.name, completed, total))
                var transferredBytes = 0L
                var lastProgressAt = System.nanoTime()
                val onBytesCopied: (Int) -> Unit = { bytes ->
                    transferredBytes += bytes
                    val now = System.nanoTime()
                    if (transferredBytes == bytes.toLong() || now - lastProgressAt >= 100_000_000L) {
                        lastProgressAt = now
                        onProgress(OperationProgress(
                            type = opType,
                            currentItemName = item.name,
                            completedItems = completed,
                            totalItems = total,
                            bytesProcessed = transferredBytes,
                            totalBytes = if (item.isDirectory) 0L else item.sizeBytes
                        ))
                    }
                }
                val conflictName = existingNames.firstOrNull { it.equals(item.name, ignoreCase = true) }
                val action = if (conflictName == null) null else applyAllAction ?: run {
                    val decision = onConflict(item.name)
                    if (decision.applyToAll) applyAllAction = decision.action
                    decision.action
                }

                if (action != ConflictAction.SKIP) {
                    val overwrite = action == ConflictAction.OVERWRITE
                    check(!overwrite || (destSource == StorageSource.LOCAL_FILE && sourcePath != null)) {
                        "此儲存位置無法安全覆蓋，請選擇保留兩份或跳過"
                    }
                    val targetName = when (action) {
                        ConflictAction.OVERWRITE -> checkNotNull(conflictName)
                        ConflictAction.KEEP_BOTH -> ConflictResolver.generateUniqueName(item.name, existingNames)
                        else -> item.name
                    }
                    val dest = File(destParentUri, targetName)
                    if (sourcePath != null && destParentPath != null) {
                        val target = File(destParentPath, targetName).canonicalFile
                        check(!PathUtils.isSameOrDescendantPath(target.path, sourcePath.path)) {
                            "不能覆蓋來源項目「${item.name}」或其上層資料夾"
                        }
                    }

                    when {
                        item.source == StorageSource.SHIZUKU || item.source == StorageSource.ROOT ||
                            destSource == StorageSource.SHIZUKU || destSource == StorageSource.ROOT -> {
                            val pfs = privilegedFileSystem ?: error("特權檔案系統尚未初始化")
                            val mode = if (item.source == StorageSource.ROOT || destSource == StorageSource.ROOT) {
                                PrivilegeMode.ROOT
                            } else {
                                PrivilegeMode.SHIZUKU
                            }
                            when {
                                item.source == destSource -> {
                                    if (isMove) pfs.moveExact(item.uri, dest.path, mode).getOrThrow()
                                    else pfs.copyExact(item.uri, dest.path, mode).getOrThrow()
                                }
                                destSource == StorageSource.LOCAL_FILE -> {
                                    writeLocalCopy(dest, overwrite) { staged ->
                                        pfs.copyOutToLocal(item.uri, staged, item.isDirectory, mode).getOrThrow()
                                    }
                                    if (isMove) pfs.delete(item.uri, mode).getOrThrow()
                                }
                                item.source == StorageSource.LOCAL_FILE -> {
                                    pfs.copyFromLocalTemp(File(item.uri), dest.path, mode).getOrThrow()
                                    if (isMove) requireSourceDeleted(item)
                                }
                                else -> throw UnsupportedOperationException("不支援跨 SAF 與特權目錄直接貼上，請先複製至內部儲存")
                            }
                        }
                        destSource == StorageSource.LOCAL_FILE -> {
                            val local = item.source == StorageSource.LOCAL_FILE
                            if (!(local && isMove && !overwrite && !pathExists(dest) && File(item.uri).renameTo(dest))) {
                                writeLocalCopy(dest, overwrite) { staged ->
                                    if (local) copyLocalRecursively(File(item.uri), staged, onBytesCopied)
                                    else copySafOrUriToLocal(item, staged, onBytesCopied)
                                }
                                if (isMove) requireSourceDeleted(item)
                            }
                        }
                        destSource == StorageSource.SAF_DOCUMENT -> {
                            val destDoc = toDocumentFile(Uri.parse(destParentUri))
                                ?: error("無法存取目標授權資料夾")
                            copyItemToSaf(item, destDoc, targetName, onBytesCopied = onBytesCopied)
                            if (isMove) requireSourceDeleted(item)
                        }
                        else -> error("不支援此目標位置")
                    }
                    existingNames.add(targetName)
                    copiedOrMoved++
                }

                completed++
                onItemHandled(item)
                onProgress(OperationProgress(opType, item.name, completed, total))
            }
            copiedOrMoved
        }
    }

    internal fun canOverwriteOnPaste(items: List<FileItem>, destSource: StorageSource): Boolean =
        destSource == StorageSource.LOCAL_FILE && items.all { storagePath(it.uri, it.source) != null }

    private fun storagePath(uri: String, source: StorageSource): File? = when (source) {
        StorageSource.LOCAL_FILE, StorageSource.SHIZUKU, StorageSource.ROOT -> File(uri)
        StorageSource.SAF_DOCUMENT -> StorageVolumeManager.localPathForSafUri(context, Uri.parse(uri))
        StorageSource.MEDIA_STORE -> null
    }

    private fun pathExists(file: File): Boolean =
        Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private suspend fun writeLocalCopy(dest: File, overwrite: Boolean, copy: suspend (File) -> Unit) {
        val workDir = Files.createTempDirectory(checkNotNull(dest.parentFile).toPath(), ".aether-copy-").toFile()
        val staged = File(workDir, "new")
        val backup = File(workDir, "original")
        try {
            copy(staged)
            currentCoroutineContext().ensureActive()
            if (overwrite && pathExists(dest)) {
                if (!staged.isDirectory && !Files.isDirectory(dest.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.move(staged.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE)
                        return
                    } catch (_: AtomicMoveNotSupportedException) {
                        // Keep a recoverable backup on providers that cannot replace atomically.
                    }
                }
                Files.move(dest.toPath(), backup.toPath())
            }
            try {
                Files.move(staged.toPath(), dest.toPath())
            } catch (failure: Exception) {
                if (pathExists(backup)) {
                    try {
                        Files.move(backup.toPath(), dest.toPath())
                    } catch (restoreFailure: Exception) {
                        failure.addSuppressed(restoreFailure)
                        throw IllegalStateException("無法恢復原始目標，備份位於 ${backup.path}", failure)
                    }
                }
                throw failure
            }
            backup.deleteTreeWithoutFollowingLinks()
        } finally {
            staged.deleteTreeWithoutFollowingLinks()
            // Leave the backup intact if it could not be restored or removed.
            workDir.delete()
        }
    }

    private fun requireSourceDeleted(item: FileItem) {
        check(deleteSourceItem(item)) { "已複製「${item.name}」，但無法完整移除來源" }
    }

    open suspend fun moveToTrash(
        items: List<FileItem>,
        onProgress: (OperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val total = items.size
        var completed = 0
        runCatching {
            for (item in items) {
                currentCoroutineContext().ensureActive()
                onProgress(
                    OperationProgress(
                        type = OperationType.TRASH,
                        currentItemName = item.name,
                        completedItems = completed,
                        totalItems = total
                    )
                )
                when (item.source) {
                    StorageSource.LOCAL_FILE -> {
                        trashRepository.stageFileToTrash(
                            sourceFile = File(item.uri),
                            originalParentUri = item.parentUri,
                            originalDisplayPath = item.displayPath,
                            source = item.source,
                            mimeType = item.mimeType
                        )
                    }
                    StorageSource.SAF_DOCUMENT -> {
                        val doc = toDocumentFile(Uri.parse(item.uri))
                            ?: throw IllegalStateException("無法存取要刪除的項目：${item.name}")
                        trashRepository.stageStreamToTrash(
                            originalName = item.name,
                            originalUri = item.uri,
                            originalParentUri = item.parentUri,
                            originalDisplayPath = item.displayPath,
                            source = item.source,
                            isDirectory = item.isDirectory,
                            sizeBytes = item.sizeBytes,
                            mimeType = item.mimeType,
                            writePayload = { payloadTarget ->
                                copyDocumentTreeToLocal(doc, payloadTarget)
                            },
                            deleteOriginal = { doc.delete() }
                        )
                    }
                    StorageSource.SHIZUKU, StorageSource.ROOT -> {
                        throw UnsupportedOperationException("特權目錄檔案請使用「直接永久刪除（需二次確認）」")
                    }
                    StorageSource.MEDIA_STORE -> {
                        throw UnsupportedOperationException("請至「瀏覽」頁面透過 SAF 授權資料夾後刪除，以啟用 30 天回收區保護")
                    }
                }
                completed++
                onProgress(
                    OperationProgress(
                        type = OperationType.TRASH,
                        currentItemName = item.name,
                        completedItems = completed,
                        totalItems = total
                    )
                )
            }
            completed
        }
    }

    open suspend fun deletePrivilegedItems(
        items: List<FileItem>,
        onProgress: (OperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val pfs = privilegedFileSystem ?: return@withContext Result.failure(IllegalStateException("特權檔案系統尚未初始化"))
        val total = items.size
        var completed = 0
        runCatching {
            for (item in items) {
                currentCoroutineContext().ensureActive()
                onProgress(OperationProgress(OperationType.PERMANENT_DELETE, item.name, completed, total))
                val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                pfs.delete(item.uri, mode).getOrThrow()
                completed++
                onProgress(OperationProgress(OperationType.PERMANENT_DELETE, item.name, completed, total))
            }
            completed
        }
    }

    open suspend fun restoreFromTrash(
        entries: List<TrashEntry>,
        onProgress: (OperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val total = entries.size
        var completed = 0
        runCatching {
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                onProgress(
                    OperationProgress(
                        type = OperationType.RESTORE,
                        currentItemName = entry.originalName,
                        completedItems = completed,
                        totalItems = total
                    )
                )
                val payload = trashRepository.payloadFileFor(entry.id)
                if (!payload.exists()) {
                    trashRepository.removeEntry(entry.id)
                    continue
                }

                val restoredToOriginal = runCatching {
                    when (runCatching { StorageSource.valueOf(entry.sourceName) }.getOrNull()) {
                        StorageSource.LOCAL_FILE -> {
                            val parent = File(entry.originalParentUri).apply { mkdirs() }
                            val existing = parent.list().orEmpty().toSet()
                            val targetName = PathUtils.resolveConflictName(entry.originalName, existing, entry.isDirectory)
                            copyLocalRecursively(payload, File(parent, targetName))
                            true
                        }
                        StorageSource.SAF_DOCUMENT -> {
                            val parentDoc = toDocumentFile(Uri.parse(entry.originalParentUri))
                            if (parentDoc != null && parentDoc.canWrite()) {
                                val existing = parentDoc.listFiles().mapNotNull { it.name }.toSet()
                                val targetName = PathUtils.resolveConflictName(entry.originalName, existing, entry.isDirectory)
                                copyLocalTreeToSaf(payload, parentDoc, targetName)
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }.getOrDefault(false)

                if (!restoredToOriginal) {
                    val fallbackDir = resolveFallbackOutputDir("已還原")
                    val existing = fallbackDir.list().orEmpty().toSet()
                    val targetName = PathUtils.resolveConflictName(entry.originalName, existing, entry.isDirectory)
                    copyLocalRecursively(payload, File(fallbackDir, targetName))
                }

                trashRepository.removeEntry(entry.id)
                completed++
                onProgress(
                    OperationProgress(
                        type = OperationType.RESTORE,
                        currentItemName = entry.originalName,
                        completedItems = completed,
                        totalItems = total
                    )
                )
            }
            completed
        }
    }

    open suspend fun compressToZip(
        items: List<FileItem>,
        destParentUri: String,
        destSource: StorageSource,
        zipName: String,
        onProgress: (OperationProgress) -> Unit
    ): Result<Unit> = compressToZipWithPassword(items, destParentUri, destSource, zipName, null, onProgress)

    open suspend fun compressToZipWithPassword(
        items: List<FileItem>,
        destParentUri: String,
        destSource: StorageSource,
        zipName: String,
        password: String?,
        onProgress: (OperationProgress) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val rawName = zipName.trim().let { if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip" }
        val validationError = PathUtils.validateFileName(rawName)
        if (validationError != null) {
            return@withContext Result.failure(IllegalArgumentException(validationError))
        }
        runCatching {
            if (!password.isNullOrEmpty() &&
                destSource == StorageSource.LOCAL_FILE &&
                items.all { it.source == StorageSource.LOCAL_FILE }
            ) {
                val parent = File(destParentUri).apply { mkdirs() }
                val existing = parent.list().orEmpty().toSet()
                val finalName = PathUtils.resolveConflictName(rawName, existing, isDirectory = false)
                val outFile = File(parent, finalName)
                ArchiveEngine.compressToZip(
                    sources = items.map { File(it.uri) },
                    destZip = outFile,
                    password = password
                ) { name, done, total ->
                    onProgress(OperationProgress(OperationType.ZIP_COMPRESS, name, done, total))
                }
                return@runCatching Unit
            }

            if (!password.isNullOrEmpty()) {
                val tempDir = File(context.cacheDir, "zip_pwd_${System.currentTimeMillis()}").apply { mkdirs() }
                try {
                    val localSources = items.mapIndexed { idx, item ->
                        val local = File(tempDir, "${idx}_${item.name}")
                        copySafOrUriToLocal(item, local)
                        local
                    }
                    val tempZip = File(tempDir, rawName)
                    ArchiveEngine.compressToZip(localSources, tempZip, password) { name, done, total ->
                        onProgress(OperationProgress(OperationType.ZIP_COMPRESS, name, done, total))
                    }
                    when (destSource) {
                        StorageSource.LOCAL_FILE -> {
                            val parent = File(destParentUri).apply { mkdirs() }
                            val finalName = PathUtils.resolveConflictName(rawName, parent.list().orEmpty().toSet(), false)
                            tempZip.copyTo(File(parent, finalName), overwrite = true)
                        }
                        StorageSource.SAF_DOCUMENT -> {
                            val parentDoc = toDocumentFile(Uri.parse(destParentUri))
                                ?: throw IllegalStateException("無法寫入目標資料夾")
                            val existing = parentDoc.listFiles().mapNotNull { it.name }.toSet()
                            val finalName = PathUtils.resolveConflictName(rawName, existing, false)
                            val outDoc = parentDoc.createFile("application/zip", finalName)
                                ?: throw IllegalStateException("無法建立加密 ZIP 檔案")
                            FileInputStream(tempZip).use { input ->
                                context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
                                    copyStreamCancellable(input, out)
                                } ?: throw IllegalStateException("無法開啟寫入串流")
                            }
                        }
                        else -> throw UnsupportedOperationException("此位置不支援建立加密壓縮檔")
                    }
                    return@runCatching Unit
                } finally {
                    runCatching { tempDir.deleteRecursively() }
                }
            }

            val zipEntries = mutableListOf<ZipInputEntry>()
            for (item in items) {
                currentCoroutineContext().ensureActive()
                collectZipEntries(item, item.name, zipEntries)
            }
            if (zipEntries.isEmpty()) {
                throw IllegalStateException("沒有可壓縮的檔案")
            }

            when (destSource) {
                StorageSource.LOCAL_FILE -> {
                    val parent = File(destParentUri).apply { mkdirs() }
                    val existing = parent.list().orEmpty().toSet()
                    val finalName = PathUtils.resolveConflictName(rawName, existing, isDirectory = false)
                    val outFile = File(parent, finalName)
                    try {
                        FileOutputStream(outFile).use { fos ->
                            ZipEngine.compressEntries(zipEntries, fos) { name, done, total ->
                                onProgress(
                                    OperationProgress(
                                        type = OperationType.ZIP_COMPRESS,
                                        currentItemName = name,
                                        completedItems = done,
                                        totalItems = total
                                    )
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        outFile.delete()
                        throw t
                    }
                }
                StorageSource.SAF_DOCUMENT -> {
                    val parentDoc = toDocumentFile(Uri.parse(destParentUri))
                        ?: throw IllegalStateException("無法寫入目標資料夾")
                    val existing = parentDoc.listFiles().mapNotNull { it.name }.toSet()
                    val finalName = PathUtils.resolveConflictName(rawName, existing, isDirectory = false)
                    val outDoc = parentDoc.createFile("application/zip", finalName)
                        ?: throw IllegalStateException("無法建立 ZIP 檔案")
                    try {
                        context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
                            ZipEngine.compressEntries(zipEntries, out) { name, done, total ->
                                onProgress(
                                    OperationProgress(
                                        type = OperationType.ZIP_COMPRESS,
                                        currentItemName = name,
                                        completedItems = done,
                                        totalItems = total
                                    )
                                )
                            }
                        } ?: throw IllegalStateException("無法開啟寫入串流")
                    } catch (t: Throwable) {
                        outDoc.delete()
                        throw t
                    }
                }
                StorageSource.SHIZUKU, StorageSource.ROOT, StorageSource.MEDIA_STORE ->
                    throw UnsupportedOperationException("無法在此檢視建立壓縮檔，請先切換至一般資料夾")
            }
            Unit
        }
    }

    open suspend fun inspectZip(item: FileItem): Result<List<ZipEntryInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                openInputStream(item)?.use { input ->
                    ZipEngine.listEntries(input)
                } ?: throw IllegalStateException("無法讀取壓縮檔")
            }
        }

    open suspend fun extractZip(
        item: FileItem,
        destParentUri: String,
        destSource: StorageSource,
        folderName: String,
        onProgress: (OperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cleanName = folderName.trim()
        val error = PathUtils.validateFileName(cleanName)
        if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

        runCatching {
            val totalHint = inspectZip(item).getOrDefault(emptyList()).size
            when (destSource) {
                StorageSource.LOCAL_FILE -> {
                    val parent = File(destParentUri).apply { mkdirs() }
                    val existing = parent.list().orEmpty().toSet()
                    val targetName = PathUtils.resolveConflictName(cleanName, existing, isDirectory = true)
                    val destDir = File(parent, targetName).apply { mkdirs() }
                    try {
                        openInputStream(item)?.use { input ->
                            ZipEngine.extractToDirectory(input, destDir) { entryName, done ->
                                onProgress(
                                    OperationProgress(
                                        type = OperationType.ZIP_EXTRACT,
                                        currentItemName = entryName,
                                        completedItems = done,
                                        totalItems = totalHint
                                    )
                                )
                            }
                        } ?: throw IllegalStateException("無法開啟壓縮檔串流")
                    } catch (t: Throwable) {
                        destDir.deleteRecursively()
                        throw t
                    }
                }
                StorageSource.SAF_DOCUMENT -> {
                    val parentDoc = toDocumentFile(Uri.parse(destParentUri))
                        ?: throw IllegalStateException("無法寫入目標資料夾")
                    val existing = parentDoc.listFiles().mapNotNull { it.name }.toSet()
                    val targetName = PathUtils.resolveConflictName(cleanName, existing, isDirectory = true)
                    val rootOut = parentDoc.createDirectory(targetName)
                        ?: throw IllegalStateException("無法建立解壓縮資料夾")
                    val dirCache = mutableMapOf<String, DocumentFile>("" to rootOut)
                    try {
                        openInputStream(item)?.use { input ->
                            ZipEngine.extractWithSink(
                                inputStream = input,
                                createDir = { rel -> getOrCreateSafDir(rootOut, rel, dirCache) },
                                createFile = { rel, entryStream ->
                                    val parentRel = rel.substringBeforeLast('/', "")
                                    val fileName = rel.substringAfterLast('/')
                                    val parentFolder = getOrCreateSafDir(rootOut, parentRel, dirCache)
                                    val doc = parentFolder.createFile(FileClassifier.mimeTypeFor(fileName), fileName)
                                        ?: throw IllegalStateException("無法建立檔案：$fileName")
                                    context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                                        copyStreamCancellable(entryStream, out)
                                    } ?: throw IllegalStateException("無法寫入檔案：$fileName")
                                },
                                onProgress = { entryName, done ->
                                    onProgress(
                                        OperationProgress(
                                            type = OperationType.ZIP_EXTRACT,
                                            currentItemName = entryName,
                                            completedItems = done,
                                            totalItems = totalHint
                                        )
                                    )
                                }
                            )
                        } ?: throw IllegalStateException("無法開啟壓縮檔串流")
                    } catch (t: Throwable) {
                        rootOut.delete()
                        throw t
                    }
                }
                StorageSource.SHIZUKU, StorageSource.ROOT, StorageSource.MEDIA_STORE -> {
                    val fallbackDir = resolveFallbackOutputDir("已解壓縮")
                    extractZip(item, fallbackDir.absolutePath, StorageSource.LOCAL_FILE, cleanName, onProgress)
                        .getOrThrow()
                }
            }
        }
    }

    open suspend fun readTextPreview(
        item: FileItem,
        maxBytes: Int = 512 * 1024
    ): Result<TextPreviewContent> = withContext(Dispatchers.IO) {
        runCatching {
            val out = ByteArrayOutputStream()
            var isTruncated = false
            val buffer = ByteArray(8 * 1024)
            openInputStream(item)?.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val remaining = maxBytes - out.size()
                    if (remaining <= 0) {
                        if (input.read() != -1) isTruncated = true
                        break
                    }
                    val toRead = minOf(buffer.size, remaining)
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
            } ?: throw IllegalStateException("無法讀取檔案內容")
            val decoded = TextEncodingUtils.decode(out.toByteArray())
            val lines = if (decoded.content.isEmpty()) 0 else decoded.content.count { it == '\n' } + 1
            TextPreviewContent(
                text = decoded.content,
                isTruncated = isTruncated,
                totalSizeBytes = item.sizeBytes,
                lineCount = lines,
                charsetName = decoded.charsetName,
                charset = decoded.charset,
                hasBom = decoded.hasBom
            )
        }
    }

    open suspend fun writeTextFile(
        item: FileItem,
        content: String,
        charset: Charset = Charsets.UTF_8,
        includeBom: Boolean = false,
        autoBackup: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = TextEncodingUtils.encode(content, charset, includeBom)
            when (item.source) {
                StorageSource.LOCAL_FILE -> {
                    val file = File(item.uri)
                    if (autoBackup && file.exists()) {
                        val bakFile = File(file.parentFile, "${file.name}.bak")
                        runCatching { file.copyTo(bakFile, overwrite = true) }
                    }
                    val tmp = File(file.parentFile, "${file.name}.aethertmp")
                    tmp.writeBytes(encoded)
                    if (!tmp.renameTo(file)) {
                        file.writeBytes(encoded)
                        tmp.delete()
                    }
                }
                StorageSource.SAF_DOCUMENT -> {
                    val uri = Uri.parse(item.uri)
                    if (autoBackup) {
                        runCatching {
                            val parentDoc = toDocumentFile(Uri.parse(item.parentUri))
                            if (parentDoc != null) {
                                val bakName = "${item.name}.bak"
                                parentDoc.findFile(bakName)?.delete()
                                val bakDoc = parentDoc.createFile("application/octet-stream", bakName)
                                if (bakDoc != null) {
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        context.contentResolver.openOutputStream(bakDoc.uri)?.use { out ->
                                            input.copyTo(out)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(encoded)
                    } ?: throw IllegalStateException("無法寫入 SAF 檔案")
                }
                StorageSource.SHIZUKU, StorageSource.ROOT -> {
                    val pfs = privilegedFileSystem ?: throw IllegalStateException("特權檔案系統尚未初始化")
                    val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                    val tempFile = File(context.cacheDir, "edit_${System.currentTimeMillis()}_${item.name}")
                    try {
                        if (autoBackup) {
                            runCatching { pfs.copyExact(item.uri, "${item.uri}.bak", mode) }
                        }
                        tempFile.writeBytes(encoded)
                        pfs.copyFromLocalTemp(tempFile, item.uri, mode).getOrThrow()
                    } finally {
                        runCatching { tempFile.delete() }
                    }
                }
                StorageSource.MEDIA_STORE -> {
                    // Category items carry a MediaStore content:// URI; write
                    // through the ContentResolver instead of refusing to save.
                    val uri = Uri.parse(item.uri)
                    if (autoBackup) {
                        runCatching {
                            val displayPath = item.displayPath.trimStart('/')
                            val parentPath = displayPath.substringBeforeLast('/', "")
                            val parentDir = if (parentPath.isBlank()) {
                                File(Environment.getExternalStorageDirectory(), "Download")
                            } else {
                                File(Environment.getExternalStorageDirectory(), parentPath)
                            }
                            if (parentDir.isDirectory) {
                                val bakFile = File(parentDir, "${item.name}.bak")
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    FileOutputStream(bakFile).use { out -> input.copyTo(out) }
                                }
                            }
                        }
                    }
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(encoded)
                    } ?: throw IllegalStateException("無法寫入 MediaStore 檔案（可能需要授權或檔案已被移除）")
                }
            }
            Unit
        }
    }

    open suspend fun materializeToLocalFile(item: FileItem, cacheSubDir: String = "viewer_tmp"): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (item.source == StorageSource.LOCAL_FILE) {
                    val direct = File(item.uri)
                    if (direct.exists()) return@runCatching direct
                }
                val dir = File(context.cacheDir, cacheSubDir).apply { mkdirs() }
                val safeName = item.name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
                val dest = File(dir, "${item.id.hashCode().toUInt()}_$safeName")
                if (item.source == StorageSource.SHIZUKU || item.source == StorageSource.ROOT) {
                    val pfs = privilegedFileSystem ?: throw IllegalStateException("特權檔案系統尚未初始化")
                    val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                    return@runCatching pfs.copyToLocalTemp(item.uri, dest, mode).getOrThrow()
                }
                openInputStream(item)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        copyStreamCancellable(input, output)
                    }
                } ?: throw IllegalStateException("無法讀取檔案：${item.name}")
                dest
            }
        }

    open suspend fun recursiveSearch(
        rootUri: String,
        source: StorageSource,
        displayPath: String,
        query: String,
        categoryFilter: FileCategory? = null,
        minSizeBytes: Long = 0L,
        maxSizeBytes: Long = 0L,
        extensionFilter: String = "",
        modifiedAfterMillis: Long = 0L,
        includeHidden: Boolean = false,
        maxResults: Int = 500
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileItem>()
        val trimmedQuery = query.trim()

        fun matches(item: FileItem): Boolean {
            if (!includeHidden && item.name.startsWith(".")) return false
            if (trimmedQuery.isNotEmpty() && !item.name.contains(trimmedQuery, ignoreCase = true)) return false
            if (categoryFilter != null && (item.isDirectory || item.category != categoryFilter)) return false
            if (minSizeBytes > 0L && (item.isDirectory || item.sizeBytes < minSizeBytes)) return false
            if (maxSizeBytes > 0L && (item.isDirectory || item.sizeBytes > maxSizeBytes)) return false
            val ext = extensionFilter.trim().trimStart('.').lowercase()
            if (ext.isNotEmpty() && (item.isDirectory || !item.name.lowercase().endsWith(".$ext"))) return false
            if (modifiedAfterMillis > 0L && item.lastModifiedMillis < modifiedAfterMillis) return false
            return true
        }

        when (source) {
            StorageSource.LOCAL_FILE -> {
                scanLocalRecursive(
                    dir = File(rootUri),
                    displayPath = displayPath,
                    depth = 0,
                    maxDepth = 8,
                    includeHidden = includeHidden,
                    shouldContinue = { results.size < maxResults },
                    onFile = { item ->
                        if (matches(item)) results.add(item)
                        results.size < maxResults
                    }
                )
            }
            StorageSource.SAF_DOCUMENT -> {
                scanSafRecursive(
                    uri = Uri.parse(rootUri),
                    displayPath = displayPath,
                    depth = 0,
                    maxDepth = 4,
                    includeHidden = includeHidden,
                    shouldContinue = { results.size < maxResults },
                    onFile = { item ->
                        if (matches(item)) results.add(item)
                        results.size < maxResults
                    }
                )
            }
            StorageSource.SHIZUKU, StorageSource.ROOT -> {
                val pfs = privilegedFileSystem ?: return@withContext emptyList()
                val mode = if (source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
                val items = pfs.listDirectory(rootUri, mode, includeHidden).getOrDefault(emptyList())
                items.filter(::matches).take(maxResults).forEach { results.add(it) }
            }
            StorageSource.MEDIA_STORE -> Unit
        }
        results
    }

    open suspend fun scanAllCategories(
        roots: List<StorageRoot>,
        includeHidden: Boolean = false
    ): Map<FileCategory, List<FileItem>> = withContext(Dispatchers.IO) {
        val merged = FileCategory.browsableCategories.associateWith { mutableListOf<FileItem>() }
        val seenKeys = mutableSetOf<String>()
        var scannedCount = 0

        fun addIfUnique(item: FileItem): Boolean {
            if (!includeHidden && item.name.startsWith(".")) return true
            if (item.category !in merged) return true
            val dedupKey = "${item.name.lowercase()}|${item.sizeBytes}|${item.lastModifiedMillis / 1000L}"
            if (seenKeys.add(dedupKey)) {
                merged.getValue(item.category).add(item)
                scannedCount++
            }
            return scannedCount < MAX_SCAN_FILES
        }

        // 1. MediaStore scan (regular permissions)
        MediaStoreScanner.scanAllCategories(context).values.flatten().forEach {
            if (!addIfUnique(it)) return@withContext merged
        }

        // 2. Real local storage roots (internal storage & mounted SD cards)
        for (root in roots) {
            if (root.source != StorageSource.LOCAL_FILE) continue
            val dir = File(root.uri)
            if (dir.exists()) {
                scanLocalRecursive(
                    dir = dir,
                    displayPath = root.label,
                    depth = 0,
                    maxDepth = 5,
                    includeHidden = includeHidden,
                    shouldContinue = { scannedCount < MAX_SCAN_FILES },
                    onFile = ::addIfUnique
                )
            }
            if (scannedCount >= MAX_SCAN_FILES) break
        }

        // 3. Authorized SAF roots scan (bounded depth so huge trees stay responsive)
        for (root in roots) {
            if (root.source != StorageSource.SAF_DOCUMENT) continue
            if (scannedCount >= MAX_SCAN_FILES) break
            scanSafRecursive(
                uri = Uri.parse(root.uri),
                displayPath = root.label,
                depth = 0,
                maxDepth = 3,
                includeHidden = includeHidden,
                shouldContinue = { scannedCount < MAX_SCAN_FILES },
                onFile = ::addIfUnique
            )
        }

        merged
    }

    open fun openWithSystemApp(item: FileItem): Boolean = openWithSystemApp(item, null)

    open fun openWithSystemApp(item: FileItem, mimeOverride: String?): Boolean {
        return runCatching {
            val contentUri = toShareableUri(item) ?: return false
            val mime = mimeOverride?.takeIf { it.isNotBlank() }
                ?: item.mimeType.ifBlank { FileClassifier.mimeTypeFor(item.name) }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(viewIntent, "選擇開啟方式").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    open fun shareItems(items: List<FileItem>): Boolean {
        if (items.isEmpty()) return false
        return runCatching {
            val uris = ArrayList(items.filter { !it.isDirectory }.mapNotNull { toShareableUri(it) })
            if (uris.isEmpty()) return false
            val intent = if (uris.size == 1) {
                val single = items.first { !it.isDirectory }
                Intent(Intent.ACTION_SEND).apply {
                    type = single.mimeType.ifBlank { FileClassifier.mimeTypeFor(single.name) }
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }.apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "分享檔案").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun toShareableUri(item: FileItem): Uri? = runCatching {
        when (item.source) {
            StorageSource.LOCAL_FILE -> FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(item.uri)
            )
            StorageSource.SAF_DOCUMENT, StorageSource.MEDIA_STORE -> Uri.parse(item.uri)
            StorageSource.SHIZUKU, StorageSource.ROOT -> {
                val direct = File(item.uri)
                if (direct.exists() && direct.canRead()) {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", direct)
                } else {
                    null
                }
            }
        }
    }.getOrNull()

    private fun openInputStream(item: FileItem): InputStream? = when (item.source) {
        StorageSource.LOCAL_FILE -> FileInputStream(File(item.uri))
        StorageSource.SAF_DOCUMENT, StorageSource.MEDIA_STORE ->
            context.contentResolver.openInputStream(Uri.parse(item.uri))
        StorageSource.SHIZUKU, StorageSource.ROOT -> {
            val direct = File(item.uri)
            if (direct.exists() && direct.canRead()) FileInputStream(direct) else null
        }
    }

    private fun toDocumentFile(uri: Uri): DocumentFile? {
        return if (DocumentsContract.isTreeUri(uri)) {
            DocumentFile.fromTreeUri(context, uri)
        } else {
            DocumentFile.fromSingleUri(context, uri)
        }
    }

    private fun deleteSourceItem(item: FileItem): Boolean = when (item.source) {
        StorageSource.LOCAL_FILE -> {
            val f = File(item.uri)
            f.deleteTreeWithoutFollowingLinks()
        }
        StorageSource.SAF_DOCUMENT -> toDocumentFile(Uri.parse(item.uri))?.delete() ?: false
        StorageSource.SHIZUKU, StorageSource.ROOT, StorageSource.MEDIA_STORE -> false
    }

    private suspend fun copyLocalRecursively(
        src: File, dest: File,
        onBytesCopied: ((Int) -> Unit)? = null
    ) {
        currentCoroutineContext().ensureActive()
        check(!Files.isSymbolicLink(src.toPath())) { "無法複製符號連結：${src.name}" }
        if (src.isDirectory) {
            if (!dest.exists() && !dest.mkdirs()) {
                throw IllegalStateException("無法建立資料夾：${dest.name}")
            }
            val children = src.listFiles() ?: error("無法讀取資料夾：${src.name}")
            for (child in children) {
                copyLocalRecursively(child, File(dest, child.name), onBytesCopied)
            }
        } else {
            dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
            FileInputStream(src).use { input ->
                FileOutputStream(dest).use { output ->
                    copyStreamCancellable(input, output, onBytesCopied)
                }
            }
        }
    }

    private suspend fun copySafOrUriToLocal(
        item: FileItem, dest: File,
        onBytesCopied: ((Int) -> Unit)? = null
    ) {
        if (item.source == StorageSource.SAF_DOCUMENT && item.isDirectory) {
            val doc = toDocumentFile(Uri.parse(item.uri))
                ?: throw IllegalStateException("無法存取資料夾：${item.name}")
            copyDocumentTreeToLocal(doc, dest, onBytesCopied)
        } else {
            dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
            openInputStream(item)?.use { input ->
                FileOutputStream(dest).use { output ->
                    copyStreamCancellable(input, output, onBytesCopied)
                }
            } ?: throw IllegalStateException("無法讀取檔案：${item.name}")
        }
    }

    private suspend fun copyDocumentTreeToLocal(
        doc: DocumentFile, dest: File,
        onBytesCopied: ((Int) -> Unit)? = null
    ) {
        currentCoroutineContext().ensureActive()
        if (doc.isDirectory) {
            if (!dest.exists() && !dest.mkdirs()) {
                throw IllegalStateException("無法建立暫存資料夾：${dest.name}")
            }
            for (child in readSafDirectory(doc.uri, "")) {
                check(child.name !in setOf(".", "..") && '/' !in child.name) {
                    "授權資料夾中的項目名稱無效"
                }
                copySafOrUriToLocal(child, File(dest, child.name), onBytesCopied)
            }
        } else {
            dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
            context.contentResolver.openInputStream(doc.uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    copyStreamCancellable(input, output, onBytesCopied)
                }
            } ?: throw IllegalStateException("無法讀取 SAF 檔案：${doc.name}")
        }
    }

    private suspend fun copyItemToSaf(
        item: FileItem,
        destParent: DocumentFile,
        targetName: String,
        copiedRoot: Uri? = null,
        onBytesCopied: ((Int) -> Unit)? = null
    ) {
        currentCoroutineContext().ensureActive()
        if (item.isDirectory) {
            val children = if (item.source == StorageSource.SAF_DOCUMENT) {
                val uri = Uri.parse(item.uri)
                check(!sameSafDocument(uri, destParent.uri) &&
                    (copiedRoot == null || !sameSafDocument(uri, copiedRoot))
                ) { "不能將資料夾複製或移動到自己內部" }
                readSafDirectory(uri, item.displayPath)
            } else {
                val listing = listDirectoryDetailed(item.uri, item.source, item.displayPath)
                check(!listing.isUnreadable) { "無法讀取資料夾：${item.name}" }
                listing.items
            }
            val targetDir = destParent.createDirectory(targetName)
                ?: throw IllegalStateException("無法建立資料夾：$targetName")
            try {
                for (child in children) {
                    copyItemToSaf(child, targetDir, child.name, copiedRoot ?: targetDir.uri, onBytesCopied)
                }
            } catch (failure: Throwable) {
                runCatching { targetDir.delete() }
                throw failure
            }
        } else {
            val mime = item.mimeType.ifBlank { FileClassifier.mimeTypeFor(targetName) }
            val targetFile = destParent.createFile(mime, targetName)
                ?: throw IllegalStateException("無法建立檔案：$targetName")
            try {
                openInputStream(item)?.use { input ->
                    context.contentResolver.openOutputStream(targetFile.uri)?.use { output ->
                        copyStreamCancellable(input, output, onBytesCopied)
                    } ?: throw IllegalStateException("無法寫入檔案：$targetName")
                } ?: throw IllegalStateException("無法讀取來源檔案：${item.name}")
            } catch (t: Throwable) {
                targetFile.delete()
                throw t
            }
        }
    }

    private fun sameSafDocument(first: Uri, second: Uri): Boolean =
        first.authority == second.authority &&
            DocumentsContract.getDocumentId(first) == DocumentsContract.getDocumentId(second)

    private suspend fun copyLocalTreeToSaf(src: File, destParent: DocumentFile, targetName: String) {
        currentCoroutineContext().ensureActive()
        if (src.isDirectory) {
            val targetDir = destParent.createDirectory(targetName)
                ?: throw IllegalStateException("無法建立資料夾：$targetName")
            for (child in src.listFiles().orEmpty()) {
                copyLocalTreeToSaf(child, targetDir, child.name)
            }
        } else {
            val mime = FileClassifier.mimeTypeFor(targetName)
            val targetFile = destParent.createFile(mime, targetName)
                ?: throw IllegalStateException("無法建立檔案：$targetName")
            FileInputStream(src).use { input ->
                context.contentResolver.openOutputStream(targetFile.uri)?.use { output ->
                    copyStreamCancellable(input, output)
                } ?: throw IllegalStateException("無法寫入檔案：$targetName")
            }
        }
    }

    private suspend fun collectZipEntries(
        item: FileItem,
        relativePath: String,
        target: MutableList<ZipInputEntry>
    ) {
        currentCoroutineContext().ensureActive()
        if (item.isDirectory) {
            val children = listDirectory(item.uri, item.source, item.displayPath)
            if (children.isEmpty()) {
                target.add(ZipInputEntry(relativePath = "$relativePath/", isDirectory = true))
            } else {
                for (child in children) {
                    collectZipEntries(child, "$relativePath/${child.name}", target)
                }
            }
        } else {
            target.add(
                ZipInputEntry(
                    relativePath = relativePath,
                    isDirectory = false,
                    sizeBytes = item.sizeBytes,
                    openStream = { openInputStream(item) }
                )
            )
        }
    }

    private fun getOrCreateSafDir(
        root: DocumentFile,
        relativePath: String,
        cache: MutableMap<String, DocumentFile>
    ): DocumentFile {
        val clean = relativePath.trim('/')
        if (clean.isEmpty()) return root
        cache[clean]?.let { return it }

        var current = root
        var running = ""
        for (segment in clean.split('/').filter { it.isNotBlank() }) {
            running = if (running.isEmpty()) segment else "$running/$segment"
            val cached = cache[running]
            if (cached != null) {
                current = cached
                continue
            }
            val found = current.findFile(segment)?.takeIf { it.isDirectory }
                ?: current.createDirectory(segment)
                ?: throw IllegalStateException("無法建立子資料夾：$segment")
            cache[running] = found
            current = found
        }
        return current
    }

    private suspend fun scanLocalRecursive(
        dir: File,
        displayPath: String,
        depth: Int,
        maxDepth: Int,
        includeHidden: Boolean,
        shouldContinue: () -> Boolean,
        onFile: (FileItem) -> Boolean
    ) {
        if (depth > maxDepth || !shouldContinue()) return
        currentCoroutineContext().ensureActive()
        val restriction = PathUtils.detectDirectoryRestriction(
            path = dir.absolutePath,
            ownPackageName = context.packageName,
            isAndroid11OrHigher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        )
        if (restriction != null) return

        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (!shouldContinue()) return
            if (!includeHidden && child.name.startsWith(".")) continue
            val childDisplay = "$displayPath/${child.name}"
            if (child.isDirectory) {
                scanLocalRecursive(
                    dir = child,
                    displayPath = childDisplay,
                    depth = depth + 1,
                    maxDepth = maxDepth,
                    includeHidden = includeHidden,
                    shouldContinue = shouldContinue,
                    onFile = onFile
                )
            } else {
                val mime = FileClassifier.mimeTypeFor(child.name)
                val category = FileClassifier.classify(child.name, mime, isDirectory = false)
                val keepGoing = onFile(
                    FileItem(
                        id = "local:${child.absolutePath}",
                        name = child.name,
                        uri = child.absolutePath,
                        parentUri = dir.absolutePath,
                        displayPath = childDisplay,
                        isDirectory = false,
                        sizeBytes = child.length().coerceAtLeast(0L),
                        lastModifiedMillis = child.lastModified().coerceAtLeast(0L),
                        mimeType = mime,
                        category = category,
                        source = StorageSource.LOCAL_FILE
                    )
                )
                if (!keepGoing) return
            }
        }
    }

    private suspend fun scanSafRecursive(
        uri: Uri,
        displayPath: String,
        depth: Int,
        maxDepth: Int,
        includeHidden: Boolean,
        shouldContinue: () -> Boolean,
        onFile: (FileItem) -> Boolean
    ) {
        if (depth > maxDepth || !shouldContinue()) return
        currentCoroutineContext().ensureActive()
        val children = listSafDirectory(uri, displayPath)
        for (child in children) {
            if (!shouldContinue()) return
            if (!includeHidden && child.name.startsWith(".")) continue
            if (child.isDirectory) {
                scanSafRecursive(
                    uri = Uri.parse(child.uri),
                    displayPath = child.displayPath,
                    depth = depth + 1,
                    maxDepth = maxDepth,
                    includeHidden = includeHidden,
                    shouldContinue = shouldContinue,
                    onFile = onFile
                )
            } else {
                if (!onFile(child)) return
            }
        }
    }

    private suspend fun copyStreamCancellable(
        input: InputStream,
        output: OutputStream,
        onBytesCopied: ((Int) -> Unit)? = null
    ) {
        val buffer = ByteArray(bufferSize)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            onBytesCopied?.invoke(read)
        }
    }
}
