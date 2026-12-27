package com.aether.files.privileged

import android.os.Process
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess

/**
 * Bound by Shizuku inside the shell (uid 2000) process via UserService.
 */
class ShizukuShellService : IShizukuShellService.Stub() {
    private val activeProcess = AtomicReference<java.lang.Process?>(null)

    override fun destroy() {
        interrupt()
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun interrupt() {
        runCatching { activeProcess.getAndSet(null)?.destroyForcibly() }
    }

    override fun exec(command: String, cwd: String): String {
        val resultJson = JSONObject()
        return try {
            val builder = ProcessBuilder("sh", "-c", command)
            val workingDir = cwd.takeIf { it.isNotBlank() }?.let { File(it) }
            if (workingDir != null && workingDir.exists() && workingDir.isDirectory) {
                builder.directory(workingDir)
            }
            val process = builder.start()
            activeProcess.set(process)

            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val outThread = Thread {
                runCatching { process.inputStream.copyTo(stdout, 8192) }
            }.apply { start() }
            val errThread = Thread {
                runCatching { process.errorStream.copyTo(stderr, 8192) }
            }.apply { start() }

            val exitCode = process.waitFor()
            outThread.join(3000)
            errThread.join(3000)
            activeProcess.compareAndSet(process, null)

            resultJson.put("exitCode", exitCode)
            resultJson.put("stdout", stdout.toString("UTF-8"))
            resultJson.put("stderr", stderr.toString("UTF-8"))
            resultJson.toString()
        } catch (e: Exception) {
            activeProcess.set(null)
            resultJson.put("exitCode", -1)
            resultJson.put("stdout", "")
            resultJson.put("stderr", e.message ?: e.javaClass.simpleName)
            resultJson.toString()
        }
    }
}
