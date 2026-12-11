package dev.malian.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
private const val ASSET_BASE_URL = "https://resources.download.minecraft.net"
private const val COMPLETE_MARKER = ".complete"
private const val MAX_PARALLEL_DOWNLOADS = 8

data class InstallProgress(val label: String, val doneBytes: Long, val totalBytes: Long) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

private class DownloadTask(
    val label: String,
    val url: String,
    val dest: File,
    val sha1: String?,
    val size: Long,
)

/** Tải và cài phiên bản Minecraft, và profile của mod loader. */
class Installer(private val dirs: GameDirs, private val platform: Platform) {

    suspend fun fetchManifest(): VersionManifest = withContext(Dispatchers.IO) {
        MalianJson.decodeFromString<VersionManifest>(Net.readText(MANIFEST_URL))
    }

    /** Đã cài xong khi có file đánh dấu hoàn tất, ghi sau khi mọi file đã tải đủ. */
    fun isInstalled(versionId: String): Boolean =
        File(dirs.versionDir(versionId), COMPLETE_MARKER).isFile

    fun deleteFiles(versionId: String) {
        dirs.versionDir(versionId).deleteRecursively()
    }

    suspend fun install(entry: VersionEntry, onProgress: (InstallProgress) -> Unit): Unit =
        withContext(Dispatchers.IO) {
            val versionDir = dirs.versionDir(entry.id)
            File(versionDir, COMPLETE_MARKER).delete()

            val metaFile = File(versionDir, "${entry.id}.json")
            downloadFile(entry.url, metaFile, entry.sha1, 0L) {}
            val meta = MalianJson.decodeFromString<VersionMeta>(metaFile.readText())

            val client = meta.downloads.client
                ?: throw IllegalStateException("Phiên bản ${entry.id} thiếu file client")
            val tasks = mutableListOf(
                DownloadTask("Minecraft ${entry.id}", client.url, File(versionDir, "${entry.id}.jar"), client.sha1, client.size),
            )

            val archBits = if (platform.arch.contains("64")) "64" else "32"
            val nativeJars = mutableListOf<File>()
            for (lib in meta.libraries) {
                if (!Rules.allowed(lib.rules, platform)) continue
                val artifact = selectArtifact(lib, platform, archBits) ?: continue
                val dest = File(dirs.libraries, artifact.path ?: mavenPath(lib.name))
                tasks += DownloadTask(lib.name, artifact.url, dest, artifact.sha1, artifact.size)
                if (isNativeLibrary(lib)) nativeJars += dest
            }

            meta.assetIndex?.let { ref ->
                val indexFile = File(dirs.assetIndexes, "${ref.id}.json")
                downloadFile(ref.url, indexFile, ref.sha1, ref.size) {}
                val index = MalianJson.decodeFromString<AssetIndexFile>(indexFile.readText())
                for (obj in index.objects.values.distinctBy { it.hash }) {
                    val prefix = obj.hash.take(2)
                    tasks += DownloadTask(
                        label = obj.hash,
                        url = "$ASSET_BASE_URL/$prefix/${obj.hash}",
                        dest = File(dirs.objects, "$prefix/${obj.hash}"),
                        sha1 = obj.hash,
                        size = obj.size,
                    )
                }
            }

            runTasks(tasks, onProgress)
            val natives = File(versionDir, "natives")
            for (jar in nativeJars) NativeExtractor.extract(jar, natives)
            File(versionDir, COMPLETE_MARKER).writeText(entry.id)
        }

    /**
     * Cài profile của mod loader cho [vanilla]. Cài phiên bản gốc trước nếu chưa có.
     * Trả về id phiên bản mới, ví dụ "fabric-loader-0.16.9-1.21.4".
     */
    suspend fun installLoader(
        loader: LoaderKind,
        vanilla: VersionEntry,
        loaderVersion: String,
        onProgress: (InstallProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        if (!isInstalled(vanilla.id)) install(vanilla, onProgress)

        val raw = Net.readText(loader.profileUrl(vanilla.id, loaderVersion))
        val profile = MalianJson.decodeFromString<VersionMeta>(raw)
        require(profile.inheritsFrom == vanilla.id) {
            "Profile ${loader.label} không khớp phiên bản ${vanilla.id}"
        }
        val id = profile.id
        val dir = dirs.versionDir(id)
        dir.mkdirs()
        File(dir, COMPLETE_MARKER).delete()
        File(dir, "$id.json").writeText(raw)

        val tasks = profile.libraries.map { lib ->
            val artifact = lib.downloads?.artifact
            val path = artifact?.path ?: mavenPath(lib.name)
            val url = artifact?.url ?: ((lib.url ?: loader.defaultMavenUrl).trimEnd('/') + "/" + path)
            DownloadTask(lib.name, url, File(dirs.libraries, path), artifact?.sha1, artifact?.size ?: 0L)
        }
        runTasks(tasks, onProgress)
        File(dir, COMPLETE_MARKER).writeText(id)
        id
    }

    private suspend fun runTasks(tasks: List<DownloadTask>, onProgress: (InstallProgress) -> Unit) {
        val total = tasks.sumOf { it.size }
        val done = AtomicLong(0L)
        onProgress(InstallProgress("Đang chuẩn bị", 0L, total))
        val gate = Semaphore(MAX_PARALLEL_DOWNLOADS)
        coroutineScope {
            tasks.map { task ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        downloadFile(task.url, task.dest, task.sha1, task.size) { delta ->
                            val now = done.addAndGet(delta)
                            onProgress(InstallProgress(task.label, now, total))
                        }
                    }
                }
            }.awaitAll()
        }
    }
}

/** Một thư viện native: có khi là map "natives" theo OS, có khi là jar riêng có "natives-" trong tên. */
internal fun isNativeLibrary(lib: Library): Boolean =
    lib.natives != null || lib.name.contains(":natives-")

/** Artifact cần tải cho nền tảng này. Thư viện native lấy từ classifiers theo tên OS. */
internal fun selectArtifact(lib: Library, platform: Platform, archBits: String): Artifact? {
    val downloads = lib.downloads ?: return null
    if (lib.natives != null) {
        val key = lib.natives[platform.osName]?.replace("\${arch}", archBits) ?: return null
        return downloads.classifiers?.get(key)
    }
    return downloads.artifact
}

/** "group:artifact:version[:classifier]" thành đường dẫn trong thư mục libraries. */
internal fun mavenPath(coords: String): String {
    val parts = coords.split(":")
    val group = parts[0]
    val artifact = parts[1]
    val version = parts[2]
    val classifier = parts.getOrNull(3)
    val file = if (classifier == null) "$artifact-$version.jar" else "$artifact-$version-$classifier.jar"
    return "${group.replace('.', '/')}/$artifact/$version/$file"
}
