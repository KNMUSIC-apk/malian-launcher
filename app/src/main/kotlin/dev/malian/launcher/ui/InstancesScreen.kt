package dev.malian.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.malian.core.Instance
import dev.malian.launcher.MalianViewModel

@Composable
fun InstancesScreen(vm: MalianViewModel) {
    val instances by vm.instances.collectAsStateWithLifecycle()
    val installed by vm.installedIds.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Instance?>(null) }
    var deleting by remember { mutableStateOf<Instance?>(null) }
    var previewId by remember { mutableStateOf<String?>(null) }
    val previewText by produceState(initialValue = "", previewId) {
        val id = previewId
        value = if (id == null) "" else "Đang tạo lệnh..."
        if (id != null) value = vm.previewLaunch(id)
    }

    Box(Modifier.fillMaxSize()) {
        if (instances.isEmpty()) {
            Text(
                text = "Chưa có instance nào. Bấm \"Tạo instance\" để bắt đầu.",
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(instances, key = { it.id }) { instance ->
                    InstanceCard(
                        instance = instance,
                        onPreview = { previewId = instance.id },
                        onRename = { renaming = instance },
                        onDelete = { deleting = instance },
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { creating = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Tạo instance") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) {
        CreateInstanceDialog(
            installed = installed,
            onDismiss = { creating = false },
            onCreate = { name, version ->
                vm.createInstance(name, version)
                creating = false
            },
        )
    }

    renaming?.let { target ->
        NameDialog(
            title = "Đổi tên instance",
            initial = target.name,
            confirm = "Lưu",
            onDismiss = { renaming = null },
            onConfirm = { name ->
                vm.renameInstance(target.id, name)
                renaming = null
            },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa instance?") },
            text = { Text("\"${target.name}\" và toàn bộ dữ liệu của nó sẽ bị xóa. Không thể hoàn tác.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteInstance(target.id)
                    deleting = null
                }) {
                    Text("Xóa", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Hủy") } },
        )
    }

    if (previewId != null) {
        AlertDialog(
            onDismissRequest = { previewId = null },
            title = { Text("Lệnh khởi chạy") },
            text = {
                SelectionContainer {
                    Text(
                        previewText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { previewId = null }) { Text("Đóng") } },
        )
    }
}

@Composable
private fun InstanceCard(
    instance: Instance,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(instance.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "Phiên bản ${instance.versionId}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onPreview) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Lệnh khởi chạy")
                }
                TextButton(onClick = onRename) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Đổi tên")
                }
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Xóa")
                }
            }
        }
    }
}

@Composable
private fun CreateInstanceDialog(
    installed: List<String>,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(installed.firstOrNull()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tạo instance mới") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tên instance") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (installed.isEmpty()) {
                    Text("Chưa có phiên bản nào được cài. Vào tab Phiên bản để cài trước.")
                } else {
                    Text("Chọn phiên bản", style = MaterialTheme.typography.labelLarge)
                    installed.forEach { id ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected == id,
                                    onClick = { selected = id },
                                    role = Role.RadioButton,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected == id, onClick = null)
                            Text(id, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            val version = selected
            TextButton(
                enabled = name.isNotBlank() && version != null,
                onClick = { if (version != null) onCreate(name, version) },
            ) {
                Text("Tạo")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
    )
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Tên") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
    )
}
