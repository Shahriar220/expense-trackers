package com.example.expensecalculator.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf

/**
 * Status bar icon color. By default the icons follow the app's theme (dark icons in light
 * mode, light icons in dark mode) — not the phone's setting. Screens that draw a colored
 * gradient behind the status bar ask for light icons with [LightStatusBarIcons].
 */
object StatusBarIcons {
    internal val lightRequests = mutableIntStateOf(0)

    /** True while some visible screen needs white icons. */
    val wantsLight: Boolean get() = lightRequests.intValue > 0
}

/** Use white status bar icons while this is in the composition and [active] is true. */
@Composable
fun LightStatusBarIcons(active: Boolean = true) {
    DisposableEffect(active) {
        if (active) StatusBarIcons.lightRequests.intValue++
        onDispose { if (active) StatusBarIcons.lightRequests.intValue-- }
    }
}
