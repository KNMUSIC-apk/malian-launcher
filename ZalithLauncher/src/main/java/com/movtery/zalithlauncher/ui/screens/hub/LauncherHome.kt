package com.movtery.zalithlauncher.ui.screens.hub

import androidx.compose.runtime.Composable
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.setting.LauncherSettings
import com.movtery.zalithlauncher.ui.guide.GuideKeys
import com.movtery.zalithlauncher.ui.screens.content.LauncherScreen
import com.movtery.zalithlauncher.viewmodel.ScreenBackStackViewModel

/**
 * Màn hình chính của malian: hub mới, hoặc giao diện cổ điển nếu người dùng đã tắt hub.
 * Hai bên nhận cùng các callback để điều hướng và chạy game.
 */
@Composable
fun LauncherHome(
    backStackViewModel: ScreenBackStackViewModel,
    navigateToVersions: (Version) -> Unit,
    onLaunchGame: (Version?) -> Unit,
    onQuickPlayServer: (Version?, String) -> Unit,
    onOpenLink: (String) -> Unit,
    startGuideOnce: (GuideKeys.Keys) -> Unit,
) {
    if (LauncherSettings.launcherHubEnabled.state) {
        MalianHub(
            backStackViewModel = backStackViewModel,
            navigateToVersions = navigateToVersions,
            onLaunchGame = onLaunchGame,
            onSwitchToClassic = { LauncherSettings.launcherHubEnabled.save(false) },
        )
    } else {
        LauncherScreen(
            backStackViewModel = backStackViewModel,
            navigateToVersions = navigateToVersions,
            onLaunchGame = onLaunchGame,
            onQuickPlayServer = onQuickPlayServer,
            onOpenLink = onOpenLink,
            startGuideOnce = startGuideOnce,
        )
    }
}
