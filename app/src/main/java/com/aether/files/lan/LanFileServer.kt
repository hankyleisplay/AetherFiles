package com.aether.files.lan

import com.aether.files.util.FileClassifier
import com.aether.files.util.FormatUtils
import kotlinx.serialization.Serializable
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class LanServerConfig(
    val port: Int = 8080,
    val sharedRootPath: String,
    val readOnly: Boolean = false,
    val username: String = "",
    val password: String = ""
) {
    val requiresAuth: Boolean get() = username.isNotBlank() || password.isNotBlank()
}

data class LanServerState(
    val isRunning: Boolean = false,
    val port: Int = 8080,
    val serverUrl: String? = null,
    val sharedRootPath: String = "",
    val readOnly: Boolean = false,
    val requiresAuth: Boolean = false,
    val errorMessage: String? = null
)

class LanFileServer(private val config: LanServerConfig) {
    companion object {
        fun resolveSafePath(sharedRoot: File, requestPath: String): File? {
            val decoded = runCatching {
                URLDecoder.decode(requestPath.substringBefore('?'), "UTF-8")
            }.getOrNull() ?: return null
            if (decoded.contains('\u0000')) return null
            val cleaned = decoded.replace('\\', '/').trimStart('/')
            val canonicalRoot = sharedRoot.canonicalFile
            val candidate = File(canonicalRoot, cleaned).canonicalFile
            val rootPath = canonicalRoot.path
            val prefix = if (rootPath.endsWith(File.separator)) rootPath else "$rootPath${File.separator}"
            return if (candidate.path == rootPath || candidate.path.startsWith(prefix)) candidate else null
        }

        fun detectLocalIpv4Address(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                interfaces.filter { it.isUp && !it.isLoopback }
                    .sortedByDescending {
                        when {
                            it.name.startsWith("wlan") -> 3
                            it.name.startsWith("eth") -> 2
                            else -> 1
                        }
                    }
                    .flatMap { it.inetAddresses.toList() }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            }.getOrNull()
        }

        private fun htmlEscape(raw: String): String = raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

        private fun xmlEscape(raw: String): String = htmlEscape(raw)

        private fun encodePathSegments(relativePath: String): String {
            return relativePath.split('/').filter { it.isNotEmpty() }.joinToString("/") { seg ->
                URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
            }
        }
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val rootDir = File(config.sharedRootPath).canonicalFile
    private val httpDateFmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("GMT")
    }

    val boundPort: Int get() = serverSocket?.localPort ?: config.port
    val isRunning: Boolean get() = running.get()

    fun start(): Int {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            throw IllegalArgumentException("分享目錄不存在：${config.sharedRootPath}")
        }
        val socket = ServerSocket(config.port)
        serverSocket = socket
        running.set(true)
        val pool = Executors.newCachedThreadPool()
        executor = pool
        pool.execute {
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute {
                    client.use { handleClient(it) }
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor?.shutdownNow() }
        executor = null
    }

    private fun handleClient(socket: Socket) {
        runCatching {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                sendText(output, 400, "Bad Request", "Invalid HTTP request line")
                return
            }
            val method = parts[0].uppercase(Locale.ROOT)
            val rawTarget = parts[1]
            val query = rawTarget.substringAfter('?', "")

            val headers = linkedMapOf<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase(Locale.ROOT)] =
                        line.substring(idx + 1).trim()
                }
            }

            if (method == "OPTIONS") {
                val resp = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("DAV: 1, 2\r\n")
                    append("Allow: OPTIONS, GET, HEAD, POST, PUT, DELETE, MKCOL, PROPFIND, MOVE, COPY\r\n")
                    append("Content-Length: 0\r\nConnection: close\r\n\r\n")
                }
                output.write(resp.toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                return
            }

            if (config.requiresAuth && !isAuthorized(headers["authorization"])) {
                val body = "需要帳號密碼才能存取 AetherFiles 區網傳檔。".toByteArray(StandardCharsets.UTF_8)
                val header = buildString {
                    append("HTTP/1.1 401 Unauthorized\r\n")
                    append("WWW-Authenticate: Basic realm=\"AetherFiles\"\r\n")
                    append("Content-Type: text/plain; charset=utf-8\r\n")
                    append("Content-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                }
                output.write(header.toByteArray(StandardCharsets.US_ASCII))
                output.write(body)
                output.flush()
                return
            }

            val targetFile = resolveSafePath(rootDir, rawTarget)
            if (targetFile == null) {
                sendText(output, 403, "Forbidden", "Access denied")
                return
            }

            val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L

            when (method) {
                "GET", "HEAD" -> handleGet(output, targetFile, method == "HEAD", query)
                "PROPFIND" -> handlePropfind(output, targetFile, headers["depth"] ?: "1", input, contentLength)
                "POST" -> handlePost(output, targetFile, query, headers, input, contentLength)
                "PUT" -> handlePut(output, targetFile, input, contentLength)
                "MKCOL" -> handleMkcol(output, targetFile)
                "DELETE" -> handleDelete(output, targetFile)
                "MOVE" -> handleMoveOrCopy(output, targetFile, headers["destination"], move = true)
                "COPY" -> handleMoveOrCopy(output, targetFile, headers["destination"], move = false)
                else -> sendText(output, 405, "Method Not Allowed", "Unsupported method: $method")
            }
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val encoded = authHeader.substring(6).trim()
        val decoded = runCatching {
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        }.getOrNull() ?: return false
        val expected = "${config.username}:${config.password}"
        return java.security.MessageDigest.isEqual(
            decoded.toByteArray(StandardCharsets.UTF_8),
            expected.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun handleGet(output: BufferedOutputStream, file: File, isHead: Boolean, query: String) {
        if (!file.exists()) {
            sendText(output, 404, "Not Found", "找不到檔案或資料夾")
            return
        }
        if (file.isDirectory) {
            val html = renderDirectoryHtml(file)
            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/html; charset=utf-8\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(StandardCharsets.US_ASCII))
            if (!isHead) output.write(bytes)
            output.flush()
            return
        }

        val mime = FileClassifier.mimeTypeFor(file.name)
        val forceDownload = query.contains("download=1")
        val encodedFileName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${file.length()}\r\n")
            synchronized(httpDateFmt) {
                append("Last-Modified: ${httpDateFmt.format(Date(file.lastModified()))}\r\n")
            }
            if (forceDownload) {
                append("Content-Disposition: attachment; filename*=UTF-8''$encodedFileName\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        if (!isHead) {
            FileInputStream(file).use { input ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                }
            }
        }
        output.flush()
    }

    private fun handlePut(
        output: BufferedOutputStream,
        target: File,
        input: BufferedInputStream,
        contentLength: Long
    ) {
        if (config.readOnly) {
            sendText(output, 403, "Forbidden", "目前為唯讀模式，不允許上傳檔案")
            return
        }
        val existed = target.exists()
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        FileOutputStream(target).use { fos ->
            val buf = ByteArray(32 * 1024)
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = input.read(buf, 0, toRead)
                if (read <= 0) break
                fos.write(buf, 0, read)
                remaining -= read
            }
        }
        if (existed) sendText(output, 204, "No Content", "")
        else sendText(output, 201, "Created", "Uploaded")
    }

    private fun handleMkcol(output: BufferedOutputStream, target: File) {
        if (config.readOnly) {
            sendText(output, 403, "Forbidden", "唯讀模式")
            return
        }
        if (target.exists()) {
            sendText(output, 405, "Method Not Allowed", "Already exists")
            return
        }
        if (target.mkdirs()) sendText(output, 201, "Created", "Created")
        else sendText(output, 500, "Internal Server Error", "Cannot create directory")
    }

    private fun handleDelete(output: BufferedOutputStream, target: File) {
        if (config.readOnly) {
            sendText(output, 403, "Forbidden", "目前為唯讀模式，不允許刪除")
            return
        }
        if (target.canonicalFile == rootDir) {
            sendText(output, 403, "Forbidden", "禁止刪除分享根目錄")
            return
        }
        if (!target.exists()) {
            sendText(output, 404, "Not Found", "Not found")
            return
        }
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (ok) sendText(output, 204, "No Content", "")
        else sendText(output, 500, "Internal Server Error", "刪除失敗")
    }

    private fun handleMoveOrCopy(
        output: BufferedOutputStream,
        source: File,
        destinationHeader: String?,
        move: Boolean
    ) {
        if (config.readOnly) {
            sendText(output, 403, "Forbidden", "目前為唯讀模式")
            return
        }
        if (destinationHeader.isNullOrBlank() || !source.exists()) {
            sendText(output, 400, "Bad Request", "Invalid destination or source")
            return
        }
        val destPath = runCatching { java.net.URI(destinationHeader).rawPath }.getOrDefault(destinationHeader)
        val dest = resolveSafePath(rootDir, destPath)
        if (dest == null) {
            sendText(output, 403, "Forbidden", "Destination out of shared root")
            return
        }
        val ok = runCatching {
            if (move) {
                source.renameTo(dest) || (source.copyRecursively(dest, overwrite = true) && source.deleteRecursively())
            } else {
                if (source.isDirectory) source.copyRecursively(dest, overwrite = true)
                else {
                    source.copyTo(dest, overwrite = true)
                    true
                }
            }
        }.getOrDefault(false)
        if (ok) sendText(output, 201, "Created", "OK")
        else sendText(output, 500, "Internal Server Error", "Operation failed")
    }

    private fun handlePost(
        output: BufferedOutputStream,
        targetDir: File,
        query: String,
        headers: Map<String, String>,
        input: BufferedInputStream,
        contentLength: Long
    ) {
        if (config.readOnly) {
            sendText(output, 403, "Forbidden", "目前為唯讀模式，不允許修改")
            return
        }
        val bodyBytes = readFixedBytes(input, contentLength.coerceAtMost(100L * 1024L * 1024L).toInt())
        val contentType = headers["content-type"].orEmpty()

        when {
            query.contains("action=mkdir") -> {
                val form = String(bodyBytes, StandardCharsets.UTF_8)
                val folderName = form.split('&').firstOrNull { it.startsWith("name=") }
                    ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }?.trim().orEmpty()
                if (folderName.isNotEmpty() && !folderName.contains('/') && !folderName.contains("..")) {
                    File(targetDir, folderName).mkdirs()
                }
                redirectBack(output, targetDir)
            }
            query.contains("action=delete") -> {
                val form = String(bodyBytes, StandardCharsets.UTF_8)
                val rel = form.split('&').firstOrNull { it.startsWith("target=") }
                    ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty()
                val victim = resolveSafePath(rootDir, rel)
                if (victim != null && victim.canonicalFile != rootDir && victim.exists()) {
                    if (victim.isDirectory) victim.deleteRecursively() else victim.delete()
                }
                redirectBack(output, targetDir)
            }
            contentType.contains("multipart/form-data", ignoreCase = true) -> {
                val boundary = contentType.substringAfter("boundary=", "").substringBefore(';').trim().trim('"')
                if (boundary.isNotEmpty() && targetDir.isDirectory) {
                    saveMultipartFile(bodyBytes, boundary, targetDir)
                }
                redirectBack(output, targetDir)
            }
            else -> redirectBack(output, targetDir)
        }
    }

    private fun saveMultipartFile(body: ByteArray, boundary: String, destDir: File) {
        val delimiter = "--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val raw = String(body, StandardCharsets.ISO_8859_1)
        val parts = raw.split(String(delimiter, StandardCharsets.ISO_8859_1))
        for (part in parts) {
            val headerEnd = part.indexOf("\r\n\r\n")
            if (headerEnd < 0) continue
            val headerBlock = part.substring(0, headerEnd)
            if (!headerBlock.contains("filename=\"")) continue
            val rawFileName = Regex("filename=\"([^\"]+)\"").find(headerBlock)?.groupValues?.get(1)
                ?: continue
            val decodedFileName = String(rawFileName.toByteArray(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8)
            val fileName = decodedFileName
                .substringAfterLast('/').substringAfterLast('\\')
                .takeIf { it.isNotBlank() && it != "." && it != ".." } ?: continue
            val safeTarget = resolveSafePath(destDir, fileName) ?: continue
            val contentStart = headerEnd + 4
            val contentEnd = (part.length - 2).coerceAtLeast(contentStart)
            val latinBytes = part.substring(contentStart, contentEnd).toByteArray(StandardCharsets.ISO_8859_1)
            FileOutputStream(safeTarget).use { it.write(latinBytes) }
        }
    }

    private fun handlePropfind(
        output: BufferedOutputStream,
        target: File,
        depth: String,
        input: BufferedInputStream,
        contentLength: Long
    ) {
        if (contentLength > 0L) {
            readFixedBytes(input, contentLength.coerceAtMost(65536L).toInt())
        }
        if (!target.exists()) {
            sendText(output, 404, "Not Found", "Not found")
            return
        }
        val items = mutableListOf(target)
        if (target.isDirectory && depth != "0") {
            items.addAll(target.listFiles().orEmpty().sortedBy { it.name.lowercase() })
        }

        val xml = buildString {
            append("""<?xml version="1.0" encoding="utf-8"?>""")
            append("""<D:multistatus xmlns:D="DAV:">""")
            for (item in items) {
                val rel = item.canonicalFile.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                val href = if (rel.isEmpty()) "/" else "/${encodePathSegments(rel)}" + if (item.isDirectory) "/" else ""
                append("<D:response>")
                append("<D:href>${xmlEscape(href)}</D:href>")
                append("<D:propstat><D:prop>")
                append("<D:displayname>${xmlEscape(item.name.ifBlank { "/" })}</D:displayname>")
                if (item.isDirectory) {
                    append("<D:resourcetype><D:collection/></D:resourcetype>")
                } else {
                    append("<D:resourcetype/>")
                    append("<D:getcontentlength>${item.length()}</D:getcontentlength>")
                    append("<D:getcontenttype>${xmlEscape(FileClassifier.mimeTypeFor(item.name))}</D:getcontenttype>")
                }
                synchronized(httpDateFmt) {
                    append("<D:getlastmodified>${httpDateFmt.format(Date(item.lastModified()))}</D:getlastmodified>")
                }
                append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>")
                append("</D:response>")
            }
            append("</D:multistatus>")
        }
        val bytes = xml.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 207 Multi-Status\r\n")
            append("Content-Type: application/xml; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun renderDirectoryHtml(dir: File): String {
        val rel = dir.canonicalFile.relativeTo(rootDir).path.replace(File.separatorChar, '/')
        val displayPath = if (rel.isEmpty()) "/" else "/$rel"
        val encodedDir = if (rel.isEmpty()) "/" else "/${encodePathSegments(rel)}/"
        val children = dir.listFiles().orEmpty()
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })

        return buildString {
            append("""<!DOCTYPE html><html lang="zh-Hant"><head><meta charset="utf-8">""")
            append("""<meta name="viewport" content="width=device-width,initial-scale=1">""")
            append("""<title>AetherFiles 區網傳檔 — ${htmlEscape(displayPath)}</title>""")
            append("""<style>body{font-family:system-ui,sans-serif;background:#0b1220;color:#e6eef8;margin:0;padding:16px}""")
            append("""h1{font-size:1.2rem;color:#22d3ee;margin:0 0 8px}a{color:#7dd3fc;text-decoration:none}""")
            append(""".card{background:#132038;border-radius:12px;padding:14px;margin-bottom:14px;border:1px solid #223556}""")
            append("""table{width:100%;border-collapse:collapse}th,td{padding:10px 8px;border-bottom:1px solid #1f3050;text-align:left}""")
            append("""button,input[type=submit]{background:#0891b2;color:#fff;border:none;border-radius:8px;padding:6px 12px;cursor:pointer}""")
            append("""input[type=text]{background:#0b1220;color:#e6eef8;border:1px solid #334e77;border-radius:8px;padding:6px 10px}</style></head><body>""")
            append("""<div class="card"><h1>AetherFiles 區網傳檔</h1><div>目前路徑：${htmlEscape(displayPath)}""")
            if (config.readOnly) append(""" <span style="color:#fbbf24">（唯讀模式）</span>""")
            append("""</div></div>""")
            if (!config.readOnly) {
                append("""<div class="card"><form method="post" action="$encodedDir" enctype="multipart/form-data" style="display:inline-block;margin-right:16px">""")
                append("""<input type="file" name="file" required> <input type="submit" value="上傳檔案"></form>""")
                append("""<form method="post" action="$encodedDir?action=mkdir" style="display:inline-block">""")
                append("""<input type="text" name="name" placeholder="新資料夾名稱" required> <input type="submit" value="建立資料夾"></form></div>""")
            }
            append("""<div class="card"><table><thead><tr><th>名稱</th><th>大小</th><th>操作</th></tr></thead><tbody>""")
            if (rel.isNotEmpty()) {
                val parentRel = rel.substringBeforeLast('/', "")
                val parentHref = if (parentRel.isEmpty()) "/" else "/${encodePathSegments(parentRel)}/"
                append("""<tr><td colspan="3"><a href="$parentHref">⬆ 上一層資料夾</a></td></tr>""")
            }
            for (item in children) {
                val itemRel = item.canonicalFile.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                val href = "/${encodePathSegments(itemRel)}" + if (item.isDirectory) "/" else ""
                val icon = if (item.isDirectory) "📁" else "📄"
                val sizeLabel = if (item.isDirectory) "—" else FormatUtils.formatFileSize(item.length())
                append("""<tr><td>$icon <a href="$href">${htmlEscape(item.name)}</a></td><td>$sizeLabel</td><td>""")
                if (!item.isDirectory) {
                    append("""<a href="$href?download=1">下載</a> """)
                }
                if (!config.readOnly) {
                    append("""<form method="post" action="$encodedDir?action=delete" style="display:inline">""")
                    append("""<input type="hidden" name="target" value="${htmlEscape(href)}">""")
                    append("""<button type="submit" style="background:#b91c1c" onclick="return confirm('確定刪除？')">刪除</button></form>""")
                }
                append("""</td></tr>""")
            }
            append("""</tbody></table></div></body></html>""")
        }
    }

    private fun redirectBack(output: BufferedOutputStream, dir: File) {
        val rel = dir.canonicalFile.relativeTo(rootDir).path.replace(File.separatorChar, '/')
        val href = if (rel.isEmpty()) "/" else "/${encodePathSegments(rel)}/"
        val resp = "HTTP/1.1 303 See Other\r\nLocation: $href\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(resp.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }

    private fun sendText(output: BufferedOutputStream, code: Int, status: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $status\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var foundAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (foundAny) out.toString("ISO-8859-1") else null
            foundAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            if (out.size() > 8192) break
        }
        return out.toString("ISO-8859-1")
    }

    private fun readFixedBytes(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) out else out.copyOf(offset)
    }
}
