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

    val versions = manifest?.versions.orEmpty()
        .filter { settings.showSnapshots || it.type == "release" }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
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

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        error?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error)
            Button(onClick = { vm.loadManifest() }, enabled = !loading) { Text("Thử lại") }
        }

        if (!settings.showSnapshots) {
            Text(
                "Đang chỉ hiện bản chính thức. Bật \"Hiện bản thử nghiệm\" trong Cài đặt để xem thêm.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            items(versions, key = { it.id }) { entry ->
                VersionRow(
                    entry = entry,
                    isInstalled = entry.id in installed,
                    isInstalling = installing == entry.id,
                    anyInstalling = installing != null,
                    progress = progress,
                    onInstall = { vm.install(entry) },
                    onUninstall = { vm.uninstall(entry.id) },
                )
            }
        }
    }
}

@Composable
private fun VersionRow(
    entry: VersionEntry,
    isInstalled: Boolean,
    isInstalling: Boolean,
    anyInstalling: Boolean,
    progress: InstallProgress?,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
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
            if (isInstalling && progress != null) {
                Spacer(Modifier.height(8.dp))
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

private fun typeLabel(type: String): String = when (type) {
    "release" -> "Bản chính thức"
    "snapshot" -> "Snapshot"
    "old_beta" -> "Beta cũ"
    "old_alpha" -> "Alpha cũ"
    else -> type
}

private fun megabytes(bytes: Long): String = "%.1f".format(bytes / 1_048_576.0)
