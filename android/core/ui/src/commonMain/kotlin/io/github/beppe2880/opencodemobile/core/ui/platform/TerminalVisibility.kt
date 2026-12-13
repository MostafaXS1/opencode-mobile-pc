package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether a terminal (full-screen destination or split pane) is currently shown, set by
 * the shared navigation and read by the desktop host's window-level key dispatchers:
 * while it is up, the terminal owns the keyboard and application shortcuts stand down
 * (except the terminal's own close toggle). Deterministic, unlike sniffing the AWT
 * focus owner's class names.
 */
class TerminalVisibility {
    var open by mutableStateOf(false)
}

val LocalTerminalVisibility = staticCompositionLocalOf { TerminalVisibility() }
