package com.aether.files.privileged

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.aether.files.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference

enum class PrivilegeMode(val labelZh: String, val badgeZh: String) {
    NORMAL("一般模式", "一般"),
    SHIZUKU("Shizuku 模式", "Shizuku (shell)"),
    ROOT("Root 模式", "Root (su)")
}

enum class ShizukuStatus(val labelZh: String) {
    NOT_INSTALLED("未安裝 Shizuku"),
    NOT_RUNNING("已安裝，但服務未啟動"),
    UNAUTHORIZED("運行中，尚未授權"),
    AUTHORIZED("已授權可用")
}

enum class RootStatus(val labelZh: String) {
    UNKNOWN("尚未偵測"),
    NOT_AVAILABLE("未偵測到 Root (su)"),
    DENIED("已拒絕或未授權"),
    AUTHORIZED("已授權可用")
}

data class ShellCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
    val combinedError: String
        get() = stderr.trim().ifBlank { stdout.trim() }.ifBlank { "命令執行失敗（exit=$exitCode）" }
}

class PrivilegedShellManager(private val context: Context) {
    companion object {
        const val SHIZUKU_PACKAGE_NAME = "moe.shizuku.privileged.api"
        const val SHIZUKU_OFFICIAL_URL = "https://shizuku.rikka.app/"
        const val REQUEST_CODE_SHIZUKU = 7401

        private val SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/debug_ramdisk/su"
        )

        fun evaluateShizukuStatus(
            isInstalled: Boolean,
            binderAlive: Boolean,
            permissionGranted: Boolean
        ): ShizukuStatus = when {
            !isInstalled -> ShizukuStatus.NOT_INSTALLED
            !binderAlive -> ShizukuStatus.NOT_RUNNING
            !permissionGranted -> ShizukuStatus.UNAUTHORIZED
            else -> ShizukuStatus.AUTHORIZED
        }
    }

    private val _shizukuStatus = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val shizukuStatus: StateFlow<ShizukuStatus> = _shizukuStatus.asStateFlow()

    private val _rootStatus = MutableStateFlow(RootStatus.UNKNOWN)
    val rootStatus: StateFlow<RootStatus> = _rootStatus.asStateFlow()

    private val _activeMode = MutableStateFlow(PrivilegeMode.NORMAL)
    val activeMode: StateFlow<PrivilegeMode> = _activeMode.asStateFlow()

    @Volatile
    private var shizukuService: IShizukuShellService? = null
    private val activeLocalProcess = AtomicReference<java.lang.Process?>(null)
    private var isServiceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shizukuService = IShizukuShellService.Stub.asInterface(service)
            isServiceBound = shizukuService != null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shizukuService = null
            isServiceBound = false
        }
    }

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ShizukuShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    fun refreshShizukuStatus(): ShizukuStatus {
        val installed = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = if (binderAlive) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }
        val status = evaluateShizukuStatus(installed, binderAlive, granted)
        _shizukuStatus.value = status
        if (status == ShizukuStatus.AUTHORIZED && !isServiceBound) {
            bindShizukuService()
        } else if (status != ShizukuStatus.AUTHORIZED && _activeMode.value == PrivilegeMode.SHIZUKU) {
            _activeMode.value = PrivilegeMode.NORMAL
        }
        return status
    }

    fun requestShizukuPermission(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshShizukuStatus()
                return true
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
            true
        }.getOrDefault(false)
    }

    fun bindShizukuService() {
        runCatching {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            }
        }
    }

    fun unbindShizukuService() {
        runCatching {
            if (isServiceBound) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
        }
        shizukuService = null
        isServiceBound = false
    }

    fun isSuBinaryPresent(): Boolean {
        if (SU_PATHS.any { runCatching { File(it).exists() }.getOrDefault(false) }) return true
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(':').any { dir ->
            dir.isNotBlank() && runCatching { File(dir, "su").exists() }.getOrDefault(false)
        }
    }

    suspend fun detectAndRequestRoot(requestInteractive: Boolean): RootStatus = withContext(Dispatchers.IO) {
        if (!isSuBinaryPresent()) {
            _rootStatus.value = RootStatus.NOT_AVAILABLE
            if (_activeMode.value == PrivilegeMode.ROOT) {
                _activeMode.value = PrivilegeMode.NORMAL
            }
            return@withContext RootStatus.NOT_AVAILABLE
        }
        if (!requestInteractive) {
            return@withContext _rootStatus.value
        }
        val result = runProcess(listOf("su", "-c", "id"), "/")
        val status = when {
            result.isSuccess && result.stdout.contains("uid=0") -> RootStatus.AUTHORIZED
            result.stderr.contains("not found", ignoreCase = true) -> RootStatus.NOT_AVAILABLE
            else -> RootStatus.DENIED
        }
        _rootStatus.value = status
        if (status != RootStatus.AUTHORIZED && _activeMode.value == PrivilegeMode.ROOT) {
            _activeMode.value = PrivilegeMode.NORMAL
        }
        status
    }

    fun setRootDeniedState() {
        _rootStatus.value = RootStatus.DENIED
        if (_activeMode.value == PrivilegeMode.ROOT) {
            _activeMode.value = PrivilegeMode.NORMAL
        }
    }

    fun setActiveMode(mode: PrivilegeMode): Boolean {
        val allowed = when (mode) {
            PrivilegeMode.NORMAL -> true
            PrivilegeMode.SHIZUKU -> refreshShizukuStatus() == ShizukuStatus.AUTHORIZED
            PrivilegeMode.ROOT -> _rootStatus.value == RootStatus.AUTHORIZED
        }
        if (allowed) {
            _activeMode.value = mode
        }
        return allowed
    }

    suspend fun exec(
        command: String,
        cwd: String = "/",
        mode: PrivilegeMode = _activeMode.value
    ): ShellCommandResult = withContext(Dispatchers.IO) {
        when (mode) {
            PrivilegeMode.ROOT -> runProcess(listOf("su", "-c", command), cwd)
            PrivilegeMode.SHIZUKU -> execViaShizuku(command, cwd)
            PrivilegeMode.NORMAL -> runProcess(listOf("sh", "-c", command), cwd)
        }
    }

    fun interruptCurrentCommand() {
        runCatching { activeLocalProcess.getAndSet(null)?.destroyForcibly() }
        runCatching { shizukuService?.interrupt() }
    }

    private fun execViaShizuku(command: String, cwd: String): ShellCommandResult {
        val service = shizukuService
        if (service != null) {
            return runCatching {
                val raw = service.exec(command, cwd)
                val obj = JSONObject(raw)
                ShellCommandResult(
                    exitCode = obj.optInt("exitCode", -1),
                    stdout = obj.optString("stdout", ""),
                    stderr = obj.optString("stderr", "")
                )
            }.getOrElse { e ->
                ShellCommandResult(-1, "", e.message ?: "Shizuku 服務呼叫失敗")
            }
        }
        bindShizukuService()
        return ShellCommandResult(
            exitCode = -1,
            stdout = "",
            stderr = "Shizuku Shell 服務尚未連線，請稍候重試或確認 Shizuku 是否正在運行。"
        )
    }

    private fun runProcess(cmd: List<String>, cwd: String): ShellCommandResult {
        return try {
            val builder = ProcessBuilder(cmd)
            val dir = cwd.takeIf { it.isNotBlank() }?.let { File(it) }
            if (dir != null && dir.exists() && dir.isDirectory && dir.canRead()) {
                builder.directory(dir)
            }
            val process = builder.start()
            activeLocalProcess.set(process)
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
            activeLocalProcess.compareAndSet(process, null)
            ShellCommandResult(
                exitCode = exitCode,
                stdout = stdout.toString("UTF-8"),
                stderr = stderr.toString("UTF-8")
            )
        } catch (e: Exception) {
            activeLocalProcess.set(null)
            ShellCommandResult(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun isShizukuAppInstalled(): Boolean {
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    SHIZUKU_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
            }
            true
        }.getOrDefault(false)
    }
}
