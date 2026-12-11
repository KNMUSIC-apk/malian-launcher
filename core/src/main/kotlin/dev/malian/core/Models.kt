package dev.malian.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Parser dùng chung. Bỏ qua khóa lạ để không vỡ khi Mojang thêm trường mới. */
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

// ---- Metadata của một phiên bản ----

@Serializable
data class VersionMeta(
    val id: String,
    val mainClass: String = "",
    val assetIndex: AssetIndexRef? = null,
    val downloads: Downloads = Downloads(),
    val libraries: List<Library> = emptyList(),
)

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
    val downloads: LibraryDownloads? = null,
    val rules: List<Rule>? = null,
    val natives: Map<String, String>? = null,
)

@Serializable
data class LibraryDownloads(val artifact: Artifact? = null)

@Serializable
data class Rule(
    val action: String,
    val os: OsRule? = null,
    val features: Map<String, Boolean>? = null,
)

@Serializable
data class OsRule(val name: String? = null, val arch: String? = null)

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

// ---- Dữ liệu của launcher lưu trên máy ----

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val versionId: String,
    val createdAt: Long,
)

@Serializable
data class Settings(val showSnapshots: Boolean = false)
