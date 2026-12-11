package dev.malian.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.util.UUID

/** Cấu trúc thư mục dữ liệu của launcher. */
class GameDirs(val root: File) {
    val versions = File(root, "versions")
    val libraries = File(root, "libraries")
    val assetsRoot = File(root, "assets")
    val assetIndexes = File(root, "assets/indexes")
    val objects = File(root, "assets/objects")
    val instances = File(root, "instances")
    val data = File(root, "data")

    init {
        listOf(versions, libraries, assetIndexes, objects, instances, data).forEach { it.mkdirs() }
    }

    fun versionDir(id: String): File = File(versions, id)
    fun instanceDir(id: String): File = File(instances, id)
}

/** Lưu một giá trị JSON vào file. Ghi qua file tạm nên không hỏng dữ liệu khi bị ngắt. */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val lock = Mutex()

    suspend fun load(): T = lock.withLock { readLocked() }

    suspend fun update(transform: (T) -> T): T = lock.withLock {
        val next = transform(readLocked())
        writeLocked(next)
        next
    }

    private fun readLocked(): T {
        if (!file.isFile) return default
        return try {
            MalianJson.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            // File hỏng: giữ lại bản .bad để không mất dữ liệu, rồi dùng giá trị mặc định.
            file.renameTo(File(file.parentFile, file.name + ".bad"))
            default
        }
    }

    private fun writeLocked(value: T) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(MalianJson.encodeToString(serializer, value))
        file.delete()
        if (!tmp.renameTo(file)) throw IOException("Không ghi được ${file.name}")
    }
}

/** Điểm vào của lõi: instance, cài đặt, cài và gỡ phiên bản, mod loader, lệnh khởi chạy. */
class MalianCore(val dirs: GameDirs, private val platform: Platform) {
    val installer = Installer(dirs, platform)
    private val planner = LaunchPlanner(dirs, platform)

    private val instanceStore = JsonFileStore(
        File(dirs.data, "instances.json"),
        ListSerializer(Instance.serializer()),
        emptyList<Instance>(),
    )
    private val settingsStore = JsonFileStore(
        File(dirs.data, "settings.json"),
        Settings.serializer(),
        Settings(),
    )

    suspend fun settings(): Settings = settingsStore.load()

    suspend fun setShowSnapshots(show: Boolean) {
        settingsStore.update { it.copy(showSnapshots = show) }
    }

    suspend fun setUsername(name: String) {
        val clean = name.trim()
        require(OfflineAccounts.isValidName(clean)) {
            "Tên chỉ gồm chữ cái, số và dấu gạch dưới, dài 3 đến 16 ký tự"
        }
        settingsStore.update { it.copy(username = clean) }
    }

    fun installedVersionIds(): List<String> =
        dirs.versions.listFiles().orEmpty()
            .filter { it.isDirectory && installer.isInstalled(it.name) }
            .map { it.name }
            .sorted()

    /** Các phiên bản đã cài mà kế thừa trực tiếp từ [versionId] (mod loader). */
    fun dependents(versionId: String): List<String> = installedVersionIds().filter { id ->
        val file = File(dirs.versionDir(id), "$id.json")
        file.isFile && runCatching {
            MalianJson.decodeFromString<VersionMeta>(file.readText()).inheritsFrom == versionId
        }.getOrDefault(false)
    }

    suspend fun uninstall(versionId: String) {
        val usedBy = listInstances().filter { it.versionId == versionId }
        require(usedBy.isEmpty()) {
            "Đang có instance dùng $versionId: ${usedBy.joinToString { it.name }}"
        }
        val loaders = dependents(versionId)
        require(loaders.isEmpty()) { "Đang có mod loader phụ thuộc: ${loaders.joinToString()}" }
        withContext(Dispatchers.IO) { installer.deleteFiles(versionId) }
    }

    suspend fun installLoader(
        loader: LoaderKind,
        vanilla: VersionEntry,
        onProgress: (InstallProgress) -> Unit,
    ): String {
        val versions = fetchLoaderVersions(loader, vanilla.id)
        val version = requireNotNull(pickLoaderVersion(versions)) {
            "Chưa có bản ${loader.label} cho ${vanilla.id}"
        }
        return installer.installLoader(loader, vanilla, version, onProgress)
    }

    suspend fun listInstances(): List<Instance> = instanceStore.load()

    suspend fun createInstance(name: String, versionId: String): Instance {
        val clean = validName(name)
        require(installer.isInstalled(versionId)) { "Phiên bản $versionId chưa được cài" }
        val instance = Instance(UUID.randomUUID().toString(), clean, versionId, System.currentTimeMillis())
        dirs.instanceDir(instance.id).mkdirs()
        instanceStore.update { it + instance }
        return instance
    }

    suspend fun renameInstance(id: String, name: String) {
        val clean = validName(name)
        instanceStore.update { list -> list.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    suspend fun deleteInstance(id: String) {
        instanceStore.update { list -> list.filterNot { it.id == id } }
        dirs.instanceDir(id).deleteRecursively()
    }

    /** Tham số khởi chạy của instance với tài khoản đang chọn. Chỉ tính, không chạy game. */
    suspend fun launchArguments(instanceId: String): List<String> {
        val instance = listInstances().firstOrNull { it.id == instanceId }
            ?: throw IllegalArgumentException("Không tìm thấy instance")
        val account = settings().username
        require(OfflineAccounts.isValidName(account)) { "Chưa đặt tên người chơi ở tab Tài khoản" }
        return withContext(Dispatchers.IO) {
            planner.buildArguments(
                versionId = instance.versionId,
                gameDir = dirs.instanceDir(instance.id),
                username = account,
                uuid = OfflineAccounts.uuidFor(account),
            )
        }
    }

    private fun validName(name: String): String {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Tên không được để trống" }
        require(clean.length <= 40) { "Tên tối đa 40 ký tự" }
        return clean
    }
}
