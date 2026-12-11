package dev.malian.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Parser dùng chung. Bỏ qua khóa lạ để không vỡ khi metadata thêm trường mới. */
val MalianJson = Json {
    ignoreUnknownKeys = true
}

// ---- Danh sách phiên bản (version_manifest_v2.json) ----

@Serializable
data class VersionManifest(
    val latest: LatestVersions,
    val versions: List<VersionEntry>,
)

@Serializable
data class LatestVersions(val release: String, val snapshot: String)

@Serializable
data class VersionEntry(
    val id: String,
    val type: String,
    val url: String,
    val sha1: String? = null,
    val releaseTime: String = "",
)

// ---- Metadata của một phiên bản (hoặc profile mod loader) ----

@Serializable
data class VersionMeta(
    val id: String,
    val type: String = "release",
    val mainClass: String = "",
    val inheritsFrom: String? = null,
    val assetIndex: AssetIndexRef? = null,
    val downloads: Downloads = Downloads(),
    val libraries: List<Library> = emptyList(),
    val arguments: Arguments? = null,
    val minecraftArguments: String? = null,
) {
    /** Gộp meta con với meta cha, cách Mojang và các loader dùng. Thư viện của con thắng khi trùng. */
    fun mergeWith(parent: VersionMeta): VersionMeta {
        val childKeys = libraries.map { libraryKey(it.name) }.toSet()
        val mergedLibraries = libraries + parent.libraries.filter { libraryKey(it.name) !in childKeys }
        val mergedArguments = if (arguments == null && parent.arguments == null) {
            null
        } else {
            Arguments(
                game = (parent.arguments?.game ?: emptyList()) + (arguments?.game ?: emptyList()),
                jvm = (parent.arguments?.jvm ?: emptyList()) + (arguments?.jvm ?: emptyList()),
            )
        }
        return copy(
            type = parent.type,
            mainClass = mainClass.ifEmpty { parent.mainClass },
            assetIndex = assetIndex ?: parent.assetIndex,
            downloads = if (downloads.client != null) downloads else parent.downloads,
            libraries = mergedLibraries,
            arguments = mergedArguments,
            minecraftArguments = minecraftArguments ?: parent.minecraftArguments,
            inheritsFrom = null,
        )
    }
}

/** Khóa thư viện bỏ phiên bản: "group:artifact" hoặc "group:artifact:classifier". */
fun libraryKey(name: String): String {
    val parts = name.split(":")
    return if (parts.size > 3) "${parts[0]}:${parts[1]}:${parts[3]}" else "${parts[0]}:${parts[1]}"
}

@Serializable
data class Downloads(val client: Artifact? = null)

@Serializable
data class Artifact(
    val url: String,
    val sha1: String,
    val size: Long = 0,
    val path: String? = null,
)

@Serializable
data class Library(
    val name: String,
    val url: String? = null,
    val downloads: LibraryDownloads? = null,
    val rules: List<Rule>? = null,
    val natives: Map<String, String>? = null,
)

@Serializable
data class LibraryDownloads(
    val artifact: Artifact? = null,
    val classifiers: Map<String, Artifact>? = null,
)

@Serializable
data class Rule(
    val action: String,
    val os: OsRule? = null,
    val features: Map<String, Boolean>? = null,
)

@Serializable
data class OsRule(val name: String? = null, val arch: String? = null)

/** Tham số game và JVM. Mỗi phần tử là chuỗi, hoặc object có "rules" và "value". */
@Serializable
data class Arguments(
    val game: List<JsonElement> = emptyList(),
    val jvm: List<JsonElement> = emptyList(),
)

// ---- Tài nguyên (assets) ----

@Serializable
data class AssetIndexRef(
    val id: String,
    val url: String,
    val sha1: String,
    val size: Long = 0,
)

@Serializable
data class AssetIndexFile(val objects: Map<String, AssetObject> = emptyMap())

@Serializable
data class AssetObject(val hash: String, val size: Long)

// ---- Dữ liệu launcher lưu trên máy ----

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val versionId: String,
    val createdAt: Long,
)

@Serializable
data class Settings(
    val showSnapshots: Boolean = false,
    val username: String = "",
    val msClientId: String = "",
    val msSession: MicrosoftSession? = null,
    val javaRuntimeUrl: String = "",
    val javaRuntimeSha1: String = "",
)
