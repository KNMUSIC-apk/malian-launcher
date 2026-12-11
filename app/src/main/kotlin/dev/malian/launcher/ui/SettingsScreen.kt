package dev.malian.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.malian.launcher.MalianViewModel

@Composable
fun SettingsScreen(vm: MalianViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val javaOutput by vm.javaOutput.collectAsStateWithLifecycle()
    val javaBusy by vm.javaBusy.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Cài đặt", style = MaterialTheme.typography.headlineSmall)

        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Hiện bản thử nghiệm", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Snapshot và bản beta, alpha cũ trong danh sách phiên bản",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.showSnapshots,
                onCheckedChange = { vm.setShowSnapshots(it) },
            )
        }

        HorizontalDivider()
        JavaSection(
            savedUrl = settings.javaRuntimeUrl,
            savedSha1 = settings.javaRuntimeSha1,
            output = javaOutput,
            busy = javaBusy,
            onSave = vm::setJavaRuntime,
            onCheck = vm::checkJava,
            onImport = vm::importJava,
        )

        HorizontalDivider()
        Text("Thư mục dữ liệu", style = MaterialTheme.typography.titleSmall)
        Text(
            vm.dataPath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(
            "malian launcher 0.1.0",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun JavaSection(
    savedUrl: String,
    savedSha1: String,
    output: String?,
    busy: Boolean,
    onSave: (String, String) -> Unit,
    onCheck: () -> Unit,
    onImport: (android.net.Uri) -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImport)
    }
    var url by remember(savedUrl) { mutableStateOf(savedUrl) }
    var sha1 by remember(savedSha1) { mutableStateOf(savedSha1) }

    Text("Java (JRE)", style = MaterialTheme.typography.titleSmall)
    Text(
        "Dán địa chỉ tới file zip JRE ARM64 dành cho Android. Launcher tải về và giải nén " +
            "vào bộ nhớ app. SHA-1 không bắt buộc.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = url,
        onValueChange = { url = it.trim() },
        label = { Text("Địa chỉ zip JRE") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = sha1,
        onValueChange = { sha1 = it.trim() },
        label = { Text("SHA-1 (không bắt buộc)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { onSave(url, sha1) },
            enabled = url != savedUrl || sha1 != savedSha1,
        ) {
            Text("Lưu")
        }
        Button(onClick = onCheck, enabled = !busy) {
            Text("Kiểm tra Java")
        }
        OutlinedButton(
            onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            enabled = !busy,
        ) {
            Text("Chọn file zip")
        }
        if (busy) CircularProgressIndicator(Modifier.padding(start = 8.dp))
    }
    output?.let {
        SelectionContainer {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
