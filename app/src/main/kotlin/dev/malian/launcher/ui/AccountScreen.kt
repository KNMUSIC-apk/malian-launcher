package dev.malian.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.malian.core.OfflineAccounts
import dev.malian.launcher.MalianViewModel

@Composable
fun AccountScreen(vm: MalianViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var name by remember(settings.username) { mutableStateOf(settings.username) }
    val valid = OfflineAccounts.isValidName(name)

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Tài khoản offline", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Tên người chơi dùng khi khởi chạy game. Chỉ gồm chữ cái, số và dấu gạch dưới, từ 3 đến 16 ký tự.",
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
                Text(
                    if (valid) "UUID: ${OfflineAccounts.uuidFor(name)}" else "Tên không hợp lệ",
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.setUsername(name) },
            enabled = valid && name != settings.username,
        ) {
            Text("Lưu")
        }
    }
}
