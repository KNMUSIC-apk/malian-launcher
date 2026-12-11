package dev.malian.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.zip.ZipFile

/** Giải nén thư viện native (.so) từ jar vào thư mục natives, bỏ META-INF. */
object NativeExtractor {
    fun extract(jar: File, destDir: File) {
        destDir.mkdirs()
        ZipFile(jar).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                if (!entry.name.endsWith(".so")) continue
                val out = File(destDir, File(entry.name).name)
                zip.getInputStream(entry).use { input ->
                    out.outputStream().use { input.copyTo(it) }
                }
            }
        }
    }
}

/** Danh tính dùng khi khởi chạy: offline ("legacy", token "0") hoặc Microsoft ("msa"). */
data class LaunchIdentity(val name: String, val uuid: String, val accessToken: String, val userType: String)

/** Metadata đã gộp theo chuỗi kế thừa, cùng file client gốc. */
data class ResolvedVersion(val id: String, val meta: VersionMeta, val clientJar: File)

private const val MAX_INHERITANCE = 8

class VersionResolver(private val dirs: GameDirs) {
    fun resolve(id: String): ResolvedVersion {
        val metas = mutableListOf<VersionMeta>()
        val ids = mutableListOf<String>()
        var current: String? = id
        while (true) {
            val cur = current ?: break
            check(ids.size < MAX_INHERITANCE) { "Chuỗi kế thừa của $id quá dài" }
            val file = File(dirs.versionDir(cur), "$cur.json")
            check(file.isFile) { "Thiếu metadata của $cur, hãy cài lại" }
            val meta = MalianJson.decodeFromString<VersionMeta>(file.readText())
            metas += meta
            ids += cur
            current = meta.inheritsFrom
        }
        val merged = metas.reduce { acc, next -> acc.mergeWith(next) }
        val root = ids.last()
        return ResolvedVersion(id, merged, File(dirs.versionDir(root), "$root.jar"))
    }
}

private val DEFAULT_JVM_ARGS = listOf("-Djava.library.path=\${natives_directory}", "-cp", "\${classpath}")
private val PLACEHOLDER = Regex("""\$\{(\w+)}""")

/**
 * Dựng tham số khởi chạy Minecraft (JVM + mainClass + tham số game).
 * Chỉ tính toán, không chạy. Việc chạy JVM là phần chưa có.
 */
class LaunchPlanner(private val dirs: GameDirs, private val platform: Platform) {
    private val resolver = VersionResolver(dirs)

    fun buildArguments(
        versionId: String,
        gameDir: File,
        username: String,
        uuid: String,
        accessToken: String = "0",
        userType: String = "legacy",
        maxMemoryMb: Int = 2048,
    ): List<String> {
        val resolved = resolver.resolve(versionId)
        val meta = resolved.meta
        check(meta.mainClass.isNotEmpty()) { "Metadata của $versionId thiếu mainClass" }
        check(resolved.clientJar.isFile) { "Thiếu file client của $versionId, hãy cài lại" }

        val libraryFiles = meta.libraries
            .filter { Rules.allowed(it.rules, platform) && !isNativeLibrary(it) }
            .map { File(dirs.libraries, it.downloads?.artifact?.path ?: mavenPath(it.name)) }
        libraryFiles.firstOrNull { !it.isFile }?.let { missing ->
            error("Thiếu thư viện ${missing.name} của $versionId, hãy cài lại")
        }

        val classpath = (libraryFiles + resolved.clientJar)
            .joinToString(File.pathSeparator) { it.absolutePath }
        val natives = File(resolved.clientJar.parentFile, "natives")

        val values = mapOf(
            "auth_player_name" to username,
            "auth_uuid" to uuid,
            "auth_access_token" to accessToken,
            "auth_xuid" to "0",
            "clientid" to "",
            "user_type" to userType,
            "version_name" to resolved.id,
            "version_type" to meta.type,
            "game_directory" to gameDir.absolutePath,
            "assets_root" to dirs.assetsRoot.absolutePath,
            "assets_index_name" to (meta.assetIndex?.id ?: ""),
            "natives_directory" to natives.absolutePath,
            "launcher_name" to "malian-launcher",
            "launcher_version" to "0.1.0",
            "classpath" to classpath,
        )

        val jvmTemplate = meta.arguments?.jvm?.let { flatten(it) }?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_JVM_ARGS
        val gameTemplate = meta.arguments?.game?.let { flatten(it) }?.takeIf { it.isNotEmpty() }
            ?: (meta.minecraftArguments?.split(" ")?.filter { it.isNotBlank() } ?: emptyList())

        val jvm = jvmTemplate.map { substitute(it, values) }.filter { !it.contains("\${") }
        val game = gameTemplate.map { substitute(it, values) }.filter { !it.contains("\${") }
        return listOf("-Xmx${maxMemoryMb}M") + jvm + meta.mainClass + game
    }

    /** Giữ lại chuỗi đúng luật, bỏ mọi object có luật không khớp (tính năng tùy chọn đang tắt). */
    private fun flatten(elements: List<JsonElement>): List<String> {
        val out = mutableListOf<String>()
        for (element in elements) {
            when (element) {
                is JsonPrimitive -> {
                    if (element.isString) out += element.content
                }
                is JsonObject -> {
                    val rules = element["rules"]?.let { MalianJson.decodeFromJsonElement(ListSerializer(Rule.serializer()), it) }
                    if (!Rules.allowed(rules, platform)) continue
                    when (val value = element["value"]) {
                        is JsonPrimitive -> out += value.content
                        is JsonArray -> value.forEach { item ->
                            (item as? JsonPrimitive)?.let { out += it.content }
                        }
                        else -> Unit
                    }
                }
                else -> Unit
            }
        }
        return out
    }

    private fun substitute(template: String, values: Map<String, String>): String =
        PLACEHOLDER.replace(template) { match -> values[match.groupValues[1]] ?: match.value }
}
