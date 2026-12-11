package dev.malian.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.item
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.malian.core.InstallProgress
import dev.malian.core.LoaderKind
import dev.malian.core.VersionEntry
import dev.malian.launcher.MalianViewModel

@Composable
fun VersionsScreen(vm: MalianViewModel) {
    val manifest by vm.manifest.collectAsStateWithLifecycle()
    val error by vm.manifestError.collectAsStateWithLifecycle()
    val loading by vm.loadingManifest.collectAsStateWithLifecycle()
    val installed by vm.installedIds.collectAsStateWithLifecycle()
    val installing by vm.installingId.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val allVersions = manifest?.versions.orEmpty()
    val manifestIds = allVersions.map { it.id }.toSet()
    val versions = allVersions.filter { settings.showSnapshots || it.type == "release" }
    val loaderIds = installed.filter { it !in manifestIds }
    val anyInstalling = installing != null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Phiên bản Minecraft",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.loadManifest() }, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Tải lại danh sách")
                }
            }
        }
        if (loading) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
        error?.let { message ->
            item {
                Text(message, color = MaterialTheme.colorScheme.error)
                Button(onClick = { vm.loadManifest() }, enabled = !loading) { Text("Thử lại") }
            }
        }
        installing?.let { key ->
            item { InstallBanner(key, progress) }
        }
        if (loaderIds.isNotEmpty()) {
            item { SectionTitle("Mod loader đã cài") }
            items(loaderIds, key = { "loader-$it" }) { id ->
                LoaderRow(id = id, enabled = !anyInstalling, onUninstall = { vm.uninstall(id) })
            }
        }
        item { SectionTitle("Phiên bản Minecraft") }
        if (!settings.showSnapshots) {
            item {
                Text(
                    "Đang chỉ hiện bản chính thức. Bật \"Hiện bản thử nghiệm\" trong Cài đặt để xem thêm.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(versions, key = { it.id }) { entry ->
            VersionRow(
                entry = entry,
                isInstalled = entry.id in installed,
                isInstalling = installing == entry.id,
                anyInstalling = anyInstalling,
                onInstall = { vm.install(entry) },
                onUninstall = { vm.uninstall(entry.id) },
                onLoader = { loader -> vm.installLoader(loader, entry) },
            )
        }
    }
}

@Composable
private fun InstallBanner(key: String, progress: InstallProgress?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Đang cài $key", style = MaterialTheme.typography.titleSmall)
            if (progress == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${progress.label} · ${megabytes(progress.doneBytes)} / ${megabytes(progress.totalBytes)} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun LoaderRow(id: String, enabled: Boolean, onUninstall: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(id, style = MaterialTheme.typography.titleSmall)
                Text(
                    "Mod loader",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onUninstall, enabled = enabled) { Text("Gỡ") }
        }
    }
}

@Composable
private fun VersionRow(
    entry: VersionEntry,
    isInstalled: Boolean,
    isInstalling: Boolean,
    anyInstalling: Boolean,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onLoader: (LoaderKind) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(entry.id, style = MaterialTheme.typography.titleMedium)
                    Text(
                        typeLabel(entry.type) + if (isInstalled) " · Đã cài" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    isInstalling -> CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                    )
                    isInstalled -> OutlinedButton(onClick = onUninstall, enabled = !anyInstalling) {
                        Text("Gỡ")
                    }
                    else -> Button(onClick = onInstall, enabled = !anyInstalling) {
                        Text("Cài")
                    }
                }
            }
            if (isInstalled && !isInstalling) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoaderKind.entries.forEach { loader ->
                        OutlinedButton(
                            onClick = { onLoader(loader) },
                            enabled = !anyInstalling,
                        ) {
                            Text("+ ${loader.label}")
                        }
                    }
                }
            }
        }
    }
}

private fun typeLabel(type: String): String = when (type) {
    "release" -> "Bản chính thức"
    "snapshot" -> "Snapshot"
    "old_beta" -> "Beta cũ"
    "old_alpha" -> "Alpha cũ"
    else -> type
}

private fun megabytes(bytes: Long): String = "%.1f".format(bytes / 1_048_576.0)
