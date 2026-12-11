package dev.malian.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.util.UUID

private const val REFRESH_MARGIN_MS = 5 * 60_000L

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

/** Điểm vào của lõi: instance, cài đặt, tài khoản, cài và gỡ phiên bản, mod loader, lệnh khởi chạy. */
class MalianCore(val dirs: GameDirs, private val platform: Platform) {
    val installer = Installer(dirs, platform)
    private val planner = LaunchPlanner(dirs, platform)
    private val microsoft = MicrosoftAuth(SystemHttp)
    val javaRuntimes = JavaRuntimes(dirs)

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

    suspend fun setMicrosoftClientId(id: String) {
        val clean = id.trim()
        require(clean.isEmpty() || isValidAzureClientId(clean)) {
            "Client ID phải có dạng xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
        }
        settingsStore.update { it.copy(msClientId = clean) }
    }

    /**
     * Đăng nhập Microsoft bằng device code. [onCode] nhận mã để người dùng nhập trên trình duyệt.
     * Hủy coroutine để dừng chờ.
     */
    suspend fun loginMicrosoft(onCode: (DeviceCode) -> Unit): MicrosoftSession {
        val clientId = settings().msClientId
        require(clientId.isNotBlank()) { "Chưa nhập Azure Client ID" }
        val code = withContext(Dispatchers.IO) { microsoft.startDeviceCode(clientId) }
        onCode(code)
        val deadline = System.currentTimeMillis() + code.expiresIn * 1000L
        var intervalMs = code.interval.coerceAtLeast(1) * 1000L
        while (true) {
            check(System.currentTimeMillis() < deadline) { "Hết thời gian đăng nhập, hãy thử lại" }
            delay(intervalMs)
            val result = withContext(Dispatchers.IO) { microsoft.pollToken(clientId, code.deviceCode) }
            when (result) {
                PollResult.Pending -> Unit
                PollResult.SlowDown -> intervalMs += 5_000L
                is PollResult.Done -> {
                    val session = withContext(Dispatchers.IO) {
                        microsoft.signIn(result.token.accessToken, result.token.refreshToken)
                    }
                    settingsStore.update { it.copy(msSession = session) }
                    return session
                }
            }
        }
    }

    suspend fun setJavaRuntime(url: String, sha1: String) {
        val cleanUrl = url.trim()
        require(cleanUrl.isEmpty() || cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            "URL JRE phải bắt đầu bằng http(s)://"
        }
        require(sha1.isBlank() || Regex("[0-9a-fA-F]{40}").matches(sha1.trim())) { "SHA-1 phải dài 40 ký tự hex" }
        settingsStore.update { it.copy(javaRuntimeUrl = cleanUrl, javaRuntimeSha1 = sha1.trim()) }
    }

    suspend fun signOutMicrosoft() {
        settingsStore.update { it.copy(msSession = null) }
    }

    /** Phiên Microsoft còn hạn, hoặc làm mới bằng refresh token nếu sắp hết hạn. */
    private suspend fun activeMicrosoftSession(s: Settings): MicrosoftSession? {
        val session = s.msSession ?: return null
        if (session.expiresAt - REFRESH_MARGIN_MS > System.currentTimeMillis()) return session
        require(s.msClientId.isNotBlank()) { "Thiếu Azure Client ID để làm mới phiên Microsoft" }
        val refreshed = withContext(Dispatchers.IO) {
            val token = microsoft.refresh(s.msClientId, session.msRefreshToken)
            microsoft.signIn(token.accessToken, token.refreshToken)
        }
        settingsStore.update { it.copy(msSession = refreshed) }
        return refreshed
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

    /** Tham số khởi chạy với danh tính đang chọn (Microsoft nếu đã đăng nhập, không thì offline). */
    suspend fun launchArguments(instanceId: String): List<String> {
        val instance = listInstances().firstOrNull { it.id == instanceId }
            ?: throw IllegalArgumentException("Không tìm thấy instance")
        val s = settings()
        val identity = activeMicrosoftSession(s)
            ?.let { LaunchIdentity(it.name, it.uuid, it.accessToken, "msa") }
            ?: run {
                require(OfflineAccounts.isValidName(s.username)) { "Chưa đặt tên người chơi ở tab Tài khoản" }
                LaunchIdentity(s.username, OfflineAccounts.uuidFor(s.username), "0", "legacy")
            }
        return withContext(Dispatchers.IO) {
            planner.buildArguments(
                versionId = instance.versionId,
                gameDir = dirs.instanceDir(instance.id),
                username = identity.name,
                uuid = identity.uuid,
                accessToken = identity.accessToken,
                userType = identity.userType,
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
