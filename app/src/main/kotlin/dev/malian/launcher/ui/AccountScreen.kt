package dev.malian.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.malian.core.OfflineAccounts
import dev.malian.core.isValidAzureClientId
import dev.malian.launcher.MalianViewModel

@Composable
fun AccountScreen(vm: MalianViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val deviceCode by vm.msDeviceCode.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OfflineSection(vm, settings.username)
        HorizontalDivider()
        MicrosoftSection(
            clientId = settings.msClientId,
            sessionName = settings.msSession?.name,
            sessionUuid = settings.msSession?.uuid,
            loginRunning = deviceCode != null,
            onSaveClientId = vm::setMicrosoftClientId,
            onLogin = vm::loginMicrosoft,
            onSignOut = vm::signOutMicrosoft,
        )
    }

    deviceCode?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Đăng nhập Microsoft") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Mở trang ${code.verificationUri}")
                    Text("2. Nhập mã này:")
                    SelectionContainer {
                        Text(
                            code.userCode,
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Text(
                        "Đang chờ bạn xác nhận trên trình duyệt...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri)))
                }) { Text("Mở trang") }
            },
            dismissButton = {
                TextButton(onClick = vm::cancelMicrosoftLogin) { Text("Hủy") }
            },
        )
    }
}

@Composable
private fun OfflineSection(vm: MalianViewModel, savedName: String) {
    var name by remember(savedName) { mutableStateOf(savedName) }
    val valid = OfflineAccounts.isValidName(name)

    Text("Tài khoản offline", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Tên người chơi dùng khi khởi chạy game khi chưa đăng nhập Microsoft. " +
            "Chỉ gồm chữ cái, số và dấu gạch dưới, từ 3 đến 16 ký tự.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Tên người chơi") },
        singleLine = true,
        isError = name.isNotEmpty() && !valid,
        supportingText = {
            Text(if (valid) "UUID: ${OfflineAccounts.uuidFor(name)}" else "Tên không hợp lệ")
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { vm.setUsername(name) },
        enabled = valid && name != savedName,
    ) {
        Text("Lưu")
    }
}

@Composable
private fun MicrosoftSection(
    clientId: String,
    sessionName: String?,
    sessionUuid: String?,
    loginRunning: Boolean,
    onSaveClientId: (String) -> Unit,
    onLogin: () -> Unit,
    onSignOut: () -> Unit,
) {
    var id by remember(clientId) { mutableStateOf(clientId) }
    val idValid = id.isBlank() || isValidAzureClientId(id.trim())

    Text("Tài khoản Microsoft", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Đăng nhập bằng tài khoản Minecraft Java Edition. Cần Azure Client ID của một ứng dụng " +
            "bạn đã đăng ký trên Azure (loại tài khoản cá nhân Microsoft, bật public client). " +
            "Launcher không chứa Client ID chung.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = id,
        onValueChange = { id = it.trim() },
        label = { Text("Azure Client ID") },
        singleLine = true,
        isError = !idValid,
        supportingText = {
            Text(if (idValid) "Dạng xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" else "Client ID không hợp lệ")
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { onSaveClientId(id) },
        enabled = idValid && id.trim() != clientId,
    ) {
        Text("Lưu Client ID")
    }

    if (sessionName != null) {
        Text("Đang đăng nhập: $sessionName", style = MaterialTheme.typography.titleMedium)
        Text(
            "UUID: ${sessionUuid.orEmpty()}",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
        OutlinedButton(onClick = onSignOut, enabled = !loginRunning) {
            Text("Đăng xuất")
        }
    } else {
        Button(
            onClick = onLogin,
            enabled = clientId.isNotBlank() && !loginRunning,
        ) {
            Text("Đăng nhập Microsoft")
        }
    }
}
