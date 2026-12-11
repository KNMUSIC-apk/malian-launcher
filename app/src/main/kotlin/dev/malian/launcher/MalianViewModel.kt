package dev.malian.launcher

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.malian.core.GameDirs
import dev.malian.core.Instance
import dev.malian.core.InstallProgress
import dev.malian.core.MalianCore
import dev.malian.core.Platform
import dev.malian.core.Settings
import dev.malian.core.VersionEntry
import dev.malian.core.VersionManifest
import kotlinx.coroutines.Dispatchers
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
            runAction(
                success = "Đã cài ${entry.id}",
                failure = "Cài ${entry.id} thất bại",
            ) {
                core.installer.install(entry) { progress.value = it }
            }
            installingId.value = null
            progress.value = null
            refreshInstalled()
        }
    }

    fun uninstall(versionId: String) {
        viewModelScope.launch {
            val used = instances.value.filter { it.versionId == versionId }
            if (used.isNotEmpty()) {
                event("Không gỡ được $versionId: đang có instance dùng phiên bản này")
                return@launch
            }
            runAction(success = "Đã gỡ $versionId", failure = "Gỡ $versionId thất bại") {
                withContext(Dispatchers.IO) { core.installer.uninstall(versionId) }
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
