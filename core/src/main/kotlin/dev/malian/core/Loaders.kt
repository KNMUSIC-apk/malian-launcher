package dev.malian.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Mod loader có thể cài bằng cách tải profile JSON, không cần chạy trình cài Java. */
enum class LoaderKind(val label: String, private val metaBase: String, val defaultMavenUrl: String) {
    FABRIC("Fabric", "https://meta.fabricmc.net/v2", "https://maven.fabricmc.net/"),
    QUILT("Quilt", "https://meta.quiltmc.org/v3", "https://maven.quiltmc.org/repository/release/");

    fun versionsUrl(minecraft: String): String = "$metaBase/versions/loader/$minecraft"

    fun profileUrl(minecraft: String, loaderVersion: String): String =
        "$metaBase/versions/loader/$minecraft/$loaderVersion/profile/json"
}

@Serializable
data class LoaderListItem(val loader: LoaderInfo)

@Serializable
data class LoaderInfo(val version: String, val stable: Boolean = false)

/** Chọn bản ổn định mới nhất; nếu không có bản ổn định thì lấy bản mới nhất. */
fun pickLoaderVersion(items: List<LoaderListItem>): String? {
    val stable = items.firstOrNull { it.loader.stable }
    return (stable ?: items.firstOrNull())?.loader?.version
}

suspend fun fetchLoaderVersions(loader: LoaderKind, minecraft: String): List<LoaderListItem> =
    withContext(Dispatchers.IO) {
        MalianJson.decodeFromString<List<LoaderListItem>>(Net.readText(loader.versionsUrl(minecraft)))
    }
