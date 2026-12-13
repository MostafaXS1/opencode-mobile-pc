package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Actions the desktop host (window, tray) asks the shared app to perform, delivered over
 * composition locals because the host sits outside the navigation graph: the tray's
 * "New session" item emits into [newSessionRequests], which the navigation host collects.
 */
class DesktopActions {
    private val newSession = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot requests to open a new session (tray menu). */
    val newSessionRequests: SharedFlow<Unit> = newSession.asSharedFlow()

    fun requestNewSession() {
        newSession.tryEmit(Unit)
    }
}

val LocalDesktopActions = staticCompositionLocalOf { DesktopActions() }

/**
 * Opens a session in its own window (tab tear-off), provided by the desktop host; null
 * where a second window is not available.
 */
val LocalPopOutSession = staticCompositionLocalOf<((String) -> Unit)?> { null }
