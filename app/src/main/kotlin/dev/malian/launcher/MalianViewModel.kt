package dev.malian.launcher

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.malian.core.DeviceCode
import dev.malian.core.GameDirs
import dev.malian.core.JvmCommand
import dev.malian.core.Instance
import dev.malian.core.InstallProgress
import dev.malian.core.LoaderKind
import dev.malian.core.MalianCore
import dev.malian.core.Platform
import dev.malian.core.Settings
import dev.malian.core.VersionEntry
import dev.malian.core.VersionManifest
import dev.malian.launcher.jvm.JvmBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MalianViewModel(application: Application) : AndroidViewModel(application) {

    private val root = File(application.filesDir, "malian")
    val dataPath: String = root.absolutePath
    private val core = MalianCore(
        GameDirs(root),
        Platform("linux", archFor(Build.SUPPORTED_ABIS.firstOrNull())),
    )

    val manifest = MutableStateFlow<VersionManifest?>(null)
    val manifestError = MutableStateFlow<String?>(null)
    val loadingManifest = MutableStateFlow(false)
    val installedIds = MutableStateFlow<List<String>>(emptyList())
    val installingId = MutableStateFlow<String?>(null)
    val progress = MutableStateFlow<InstallProgress?>(null)
    val instances = MutableStateFlow<List<Instance>>(emptyList())
    val settings = MutableStateFlow(Settings())

    val msDeviceCode = MutableStateFlow<DeviceCode?>(null)
    val javaOutput = MutableStateFlow<String?>(null)
    val javaBusy = MutableStateFlow(false)
    private var loginJob: Job? = null

    private val events = Channel<String>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    init {
        viewModelScope.launch {
            settings.value = core.settings()
            instances.value = core.listInstances()
            refreshInstalled()
        }
        loadManifest()
    }

    fun loadManifest() {
        if (loadingManifest.value) return
        viewModelScope.launch {
            loadingManifest.value = true
            manifestError.value = null
            try {
                manifest.value = core.installer.fetchManifest()
            } catch (e: Exception) {
                manifestError.value = "Không tải được danh sách phiên bản: ${e.message ?: "lỗi không rõ"}"
            } finally {
                loadingManifest.value = false
            }
        }
    }

    fun install(entry: VersionEntry) {
        if (installingId.value != null) return
        viewModelScope.launch {
            installingId.value = entry.id
            runAction(success = "Đã cài ${entry.id}", failure = "Cài ${entry.id} thất bại") {
                core.installer.install(entry) { progress.value = it }
            }
            finishInstall()
        }
    }

    fun installLoader(loader: LoaderKind, vanilla: VersionEntry) {
        if (installingId.value != null) return
        viewModelScope.launch {
            val key = "${loader.label} ${vanilla.id}"
            installingId.value = key
            runAction(success = "Đã cài $key", failure = "Cài $key thất bại") {
                core.installLoader(loader, vanilla) { progress.value = it }
            }
            finishInstall()
        }
    }

    fun uninstall(versionId: String) {
        viewModelScope.launch {
            runAction(success = "Đã gỡ $versionId", failure = "Không gỡ được $versionId") {
                core.uninstall(versionId)
            }
            refreshInstalled()
        }
    }

    fun createInstance(name: String, versionId: String) {
        viewModelScope.launch {
            runAction(success = "Đã tạo instance", failure = "Không tạo được instance") {
                core.createInstance(name, versionId)
            }
            reloadInstances()
        }
    }

    fun renameInstance(id: String, name: String) {
        viewModelScope.launch {
            runAction(success = "Đã đổi tên", failure = "Không đổi được tên") {
                core.renameInstance(id, name)
            }
            reloadInstances()
        }
    }

    fun deleteInstance(id: String) {
        viewModelScope.launch {
            runAction(success = "Đã xóa instance", failure = "Không xóa được instance") {
                core.deleteInstance(id)
            }
            reloadInstances()
        }
    }

    fun setShowSnapshots(show: Boolean) {
        viewModelScope.launch {
            runAction(success = null, failure = "Không lưu được cài đặt") {
                core.setShowSnapshots(show)
            }
            settings.value = core.settings()
        }
    }

    fun setUsername(name: String) {
        viewModelScope.launch {
            runAction(success = "Đã lưu tên người chơi", failure = "Không lưu được tên") {
                core.setUsername(name)
            }
            settings.value = core.settings()
        }
    }

    /** Lệnh khởi chạy của instance, mỗi tham số một dòng. Trả về thông báo lỗi nếu không tạo được. */
    suspend fun previewLaunch(instanceId: String): String = try {
        core.launchArguments(instanceId).joinToString("\n")
    } catch (e: Exception) {
        "Không tạo được lệnh: ${e.message ?: "lỗi không rõ"}"
    }

    fun setMicrosoftClientId(id: String) {
        viewModelScope.launch {
            runAction(success = "Đã lưu Client ID", failure = "Không lưu được Client ID") {
                core.setMicrosoftClientId(id)
            }
            settings.value = core.settings()
        }
    }

    fun loginMicrosoft() {
        if (loginJob?.isActive == true) return
        loginJob = viewModelScope.launch {
            try {
                runAction(success = "Đã đăng nhập Microsoft", failure = "Đăng nhập Microsoft thất bại") {
                    core.loginMicrosoft { msDeviceCode.value = it }
                }
            } finally {
                msDeviceCode.value = null
                viewModelScope.launch { settings.value = core.settings() }
            }
        }
    }

    fun cancelMicrosoftLogin() {
        loginJob?.cancel()
    }

    fun signOutMicrosoft() {
        viewModelScope.launch {
            runAction(success = "Đã đăng xuất Microsoft", failure = "Không đăng xuất được") {
                core.signOutMicrosoft()
            }
            settings.value = core.settings()
        }
    }

    fun setJavaRuntime(url: String, sha1: String) {
        viewModelScope.launch {
            runAction(success = "Đã lưu địa chỉ JRE", failure = "Không lưu được JRE") {
                core.setJavaRuntime(url, sha1)
            }
            settings.value = core.settings()
        }
    }

    /** Tải JRE nếu chưa có, rồi chạy `java -version` để kiểm tra JVM hoạt động trên máy. */
    fun checkJava() {
        if (javaBusy.value) return
        viewModelScope.launch {
            javaBusy.value = true
            javaOutput.value = "Đang chuẩn bị JRE..."
            try {
                val s = core.settings()
                val libs = core.javaRuntimes.installed() ?: run {
                    require(s.javaRuntimeUrl.isNotBlank()) { "Chưa nhập địa chỉ JRE ở tab Cài đặt" }
                    javaOutput.value = "Đang tải JRE..."
                    withContext(Dispatchers.IO) {
                        core.javaRuntimes.install(s.javaRuntimeUrl, s.javaRuntimeSha1)
                    }
                }
                javaOutput.value = "Đang chạy java -version..."
                val log = File(root, "java-version.log")
                val code = withContext(Dispatchers.IO) {
                    JvmBridge.runJli(
                        libs.jvm.absolutePath,
                        libs.jli.absolutePath,
                        log.absolutePath,
                        JvmCommand.versionCheck().toTypedArray(),
                    )
                }
                val text = if (log.isFile) log.readText() else ""
                javaOutput.value = "Mã thoát: $code\n$text".trimEnd()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                javaOutput.value = "Lỗi: ${e.message ?: e::class.simpleName}"
            } finally {
                javaBusy.value = false
            }
        }
    }

    /** Nạp JRE từ file zip người dùng chọn trên máy, rồi kiểm tra như nút Kiểm tra Java. */
    fun importJava(uri: Uri) {
        if (javaBusy.value) return
        viewModelScope.launch {
            javaBusy.value = true
            javaOutput.value = "Đang nạp JRE từ file..."
            val tmp = File(root, "import.zip")
            val ok = try {
                withContext(Dispatchers.IO) {
                    val input = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: error("Không mở được file đã chọn")
                    input.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    core.javaRuntimes.installFromZip(tmp, "import")
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                javaOutput.value = "Lỗi nạp JRE: ${e.message ?: e::class.simpleName}"
                false
            } finally {
                tmp.delete()
                javaBusy.value = false
            }
            if (ok) checkJava()
        }
    }

    private suspend fun finishInstall() {
        installingId.value = null
        progress.value = null
        refreshInstalled()
    }

    private suspend fun reloadInstances() {
        instances.value = core.listInstances()
    }

    private suspend fun refreshInstalled() {
        installedIds.value = withContext(Dispatchers.IO) { core.installedVersionIds() }
    }

    private suspend fun runAction(success: String?, failure: String, block: suspend () -> Unit) {
        try {
            block()
            success?.let { event(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            event("$failure: ${e.message ?: "lỗi không rõ"}")
        }
    }

    private fun event(message: String) {
        events.trySend(message)
    }
}

private fun archFor(abi: String?): String = when (abi) {
    "arm64-v8a" -> "arm64"
    "x86_64" -> "x86_64"
    "x86" -> "x86"
    else -> "arm"
}
