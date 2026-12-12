package io.github.beppe2880.opencodemobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

internal actual fun lockDialogProperties() = DialogProperties(
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
)

/** There are no system bars to restyle around a desktop window. */
@Composable
internal actual fun LockWindowBars(dark: Boolean) = Unit
