package dev.malian.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.util.UUID

/** Cấu trúc thư mục dữ liệu của launcher. */
class GameDirs(val root: File) {
    val versions = File(root, "versions")
    val libraries = File(root, "libraries")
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

/** Điểm vào của lõi: quản lý instance, cài đặt và việc cài phiên bản. */
class MalianCore(val dirs: GameDirs, platform: Platform) {
    val installer = Installer(dirs, platform)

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

    fun installedVersionIds(): List<String> =
        dirs.versions.listFiles().orEmpty()
            .filter { it.isDirectory && installer.isInstalled(it.name) }
            .map { it.name }
            .sorted()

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

    private fun validName(name: String): String {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Tên không được để trống" }
        require(clean.length <= 40) { "Tên tối đa 40 ký tự" }
        return clean
    }
}
