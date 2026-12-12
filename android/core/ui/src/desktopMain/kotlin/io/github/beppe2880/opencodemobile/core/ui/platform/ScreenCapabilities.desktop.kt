package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable

/** A desktop window is a large screen: the chat sits beside the session list. */
@Composable
actual fun rememberScreenCapabilities(): ScreenCapabilities = ScreenCapabilities.Tablet.copy(desktop = true)
