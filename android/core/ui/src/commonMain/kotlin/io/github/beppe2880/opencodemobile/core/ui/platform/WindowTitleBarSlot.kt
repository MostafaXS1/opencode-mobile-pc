package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * A slot inside the desktop app's own title bar (see the desktop `Main`): when the user chose
 * the app's window decorations, the session tabs sit in the title bar beside the app name
 * instead of in a row below it. The desktop host provides the slot; the shared navigation
 * fills it while tabs are showing. Disabled (the default) everywhere else.
 */
class TitleBarSlot(val enabled: Boolean) {
    var content: (@Composable () -> Unit)? by mutableStateOf(null)
}

val LocalTitleBarSlot = staticCompositionLocalOf { TitleBarSlot(enabled = false) }
