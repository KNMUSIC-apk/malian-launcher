package com.movtery.zalithlauncher.ui.screens.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.version.installed.VersionsManager
import com.movtery.zalithlauncher.ui.screens.NormalNavKey
import com.movtery.zalithlauncher.ui.screens.content.FirstLoginMenu
import com.movtery.zalithlauncher.viewmodel.ScreenBackStackViewModel

private val Accent = Color(0xFF5BD17A)
private val AccentDeep = Color(0xFF145C31)
private val RailWidth = 84.dp

/**
 * Hub của malian: một cột điều hướng gọn bên trái, thẻ phiên bản đang chọn ở trên,
 * và danh sách phiên bản để chơi ngay bằng một chạm.
 */
@Composable
fun MalianHub(
    backStackViewModel: ScreenBackStackViewModel,
    navigateToVersions: (Version) -> Unit,
    onLaunchGame: (Version?) -> Unit,
    onSwitchToClassic: () -> Unit,
) {
    val versions by VersionsManager.versions.collectAsState()
    val current by VersionsManager.currentVersion.collectAsState()
    val playable = remember(versions) { versions.filter { it.isValid() } }
    val currentPlayable = current?.takeIf { it.isValid() }

    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Rail(
            onVersions = { backStackViewModel.mainScreen.navigateTo(NormalNavKey.VersionsManager) },
            onAccount = {
                backStackViewModel.mainScreen.navigateTo(
                    NormalNavKey.AccountManager(FirstLoginMenu.NONE)
                )
            },
            onMultiplayer = { backStackViewModel.mainScreen.navigateTo(NormalNavKey.Multiplayer) },
            onClassic = onSwitchToClassic,
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "malian",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                HeroCard(
                    current = currentPlayable,
                    onPlay = { onLaunchGame(currentPlayable) },
                    onChange = { current?.let(navigateToVersions) },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Phiên bản",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            if (playable.isEmpty()) {
                item {
                    EmptyState(onOpen = { backStackViewModel.mainScreen.navigateTo(NormalNavKey.VersionsManager) })
                }
            } else {
                items(playable, key = { it.getVersionName() }) { version ->
                    VersionRow(
                        version = version,
                        selected = version.getVersionName() == currentPlayable?.getVersionName(),
                        onOpen = { navigateToVersions(version) },
                        onPlay = { onLaunchGame(version) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Rail(
    onVersions: () -> Unit,
    onAccount: () -> Unit,
    onMultiplayer: () -> Unit,
    onClassic: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(RailWidth)
            .fillMaxSize()
            .padding(vertical = 16.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailItem("Phiên bản", onVersions)
        RailItem("Tài khoản", onAccount)
        RailItem("Nhiều người", onMultiplayer)
        Spacer(Modifier.weight(1f))
        RailItem("Giao diện cũ", onClassic)
    }
}

@Composable
private fun RailItem(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HeroCard(current: Version?, onPlay: () -> Unit, onChange: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(AccentDeep, Accent.copy(alpha = 0.55f))))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (current == null) "Chưa chọn phiên bản" else "Sẵn sàng chơi",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.8f),
        )
        Text(
            current?.getVersionName() ?: "Hãy tải một phiên bản",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        if (current != null) {
            Text(
                current.getVersionSummary(),
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.75f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay, enabled = current != null) {
                Text("Chơi")
            }
            TextButton(onClick = onChange, enabled = current != null) {
                Text("Đổi cài đặt", color = Color.White)
            }
        }
    }
}

@Composable
private fun VersionRow(
    version: Version,
    selected: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) Accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                version.getVersionName(),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                version.getVersionSummary(),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalButton(onClick = onPlay) {
            Text("Chơi")
        }
    }
}

@Composable
private fun EmptyState(onOpen: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Chưa có phiên bản nào được cài.",
            color = MaterialTheme.colorScheme.onSurface,
        )
        Button(onClick = onOpen) {
            Text("Mở mục Phiên bản")
        }
    }
}
