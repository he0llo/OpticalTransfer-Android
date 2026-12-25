package he.opticaltransfer.llo.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.feature.receive.ReceiveScreen
import he.opticaltransfer.llo.feature.receive.ReceiveViewModel
import he.opticaltransfer.llo.feature.send.SendScreen
import he.opticaltransfer.llo.feature.send.SendViewModel
import he.opticaltransfer.llo.feature.settings.AboutScreen
import he.opticaltransfer.llo.feature.settings.SettingsScreen
import he.opticaltransfer.llo.feature.settings.SettingsViewModel
import he.opticaltransfer.llo.ui.components.CapsuleNavItem
import he.opticaltransfer.llo.ui.components.FloatingCapsuleNavBar

enum class AppDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    SEND(R.string.nav_send, Icons.Rounded.FileUpload, Icons.Outlined.FileUpload),
    RECEIVE(R.string.nav_receive, Icons.Rounded.QrCodeScanner, Icons.Outlined.QrCodeScanner),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
}

private enum class NavPage {
    SEND,
    RECEIVE,
    SETTINGS,
    ABOUT,
}

@Composable
fun AppNavigation(
    sendViewModel: SendViewModel,
    receiveViewModel: ReceiveViewModel,
    settingsViewModel: SettingsViewModel,
    jumpToSendNonce: Int,
    hapticsEnabled: Boolean,
) {
    var page by remember { mutableStateOf(NavPage.SEND) }
    var sendFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(jumpToSendNonce) {
        if (jumpToSendNonce > 0) page = NavPage.SEND
    }

    val isFullscreen = page == NavPage.SEND && sendFullscreen
    val showBottomCapsule = !isFullscreen && page != NavPage.ABOUT
    val selectedDest = when (page) {
        NavPage.SEND -> AppDestination.SEND
        NavPage.RECEIVE -> AppDestination.RECEIVE
        NavPage.SETTINGS, NavPage.ABOUT -> AppDestination.SETTINGS
    }

    val navItems = AppDestination.entries.map { dest ->
        CapsuleNavItem(
            key = dest,
            label = stringResource(dest.labelRes),
            selectedIcon = dest.selectedIcon,
            unselectedIcon = dest.unselectedIcon,
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val contentInsetsModifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
            }

            Box(modifier = contentInsetsModifier) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal
                        val enter = fadeIn(
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        ) + slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            initialOffsetX = { w ->
                                if (forward) (w * 0.14f).toInt() else -(w * 0.14f).toInt()
                            },
                        ) + scaleIn(
                            initialScale = 0.98f,
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        )
                        val exit = fadeOut(
                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        ) + slideOutHorizontally(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            targetOffsetX = { w ->
                                if (forward) -(w * 0.08f).toInt() else (w * 0.08f).toInt()
                            },
                        )
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "screenSwitch",
                ) { target ->
                    when (target) {
                        NavPage.SEND -> SendScreen(
                            viewModel = sendViewModel,
                            onFullscreenChanged = { sendFullscreen = it },
                        )
                        NavPage.RECEIVE -> ReceiveScreen(viewModel = receiveViewModel)
                        NavPage.SETTINGS -> SettingsScreen(
                            viewModel = settingsViewModel,
                            onOpenAbout = { page = NavPage.ABOUT },
                        )
                        NavPage.ABOUT -> AboutScreen(
                            onBack = { page = NavPage.SETTINGS },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showBottomCapsule,
                enter = fadeIn(tween(220)) + slideInVertically { it },
                exit = fadeOut(tween(160)) + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                FloatingCapsuleNavBar(
                    items = navItems,
                    selected = selectedDest,
                    onSelect = { dest ->
                        if (page == NavPage.RECEIVE && dest != AppDestination.RECEIVE) {
                            receiveViewModel.stopScanning()
                        }
                        page = when (dest) {
                            AppDestination.SEND -> NavPage.SEND
                            AppDestination.RECEIVE -> NavPage.RECEIVE
                            AppDestination.SETTINGS -> NavPage.SETTINGS
                        }
                    },
                    hapticsEnabled = hapticsEnabled,
                )
            }
        }
    }
}
