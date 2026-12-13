package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** One shortcut key press, as the desktop host's window-level key dispatcher sees it. */
data class DesktopKeyStroke(
    val key: Key,
    val ctrl: Boolean = false,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val meta: Boolean = false,
)

/**
 * Shortcut key presses delivered by the desktop host's AWT key dispatcher. Compose preview
 * handlers only fire while a text field holds focus, so window-level shortcuts (tabs,
 * leader, terminal…) travel this bus instead and work whatever has focus.
 */
class DesktopKeyboard {
    private val strokes = MutableSharedFlow<DesktopKeyStroke>(extraBufferCapacity = 16)

    /** Key presses to handle, in order. */
    val keyStrokes: SharedFlow<DesktopKeyStroke> = strokes.asSharedFlow()

    fun send(stroke: DesktopKeyStroke) {
        strokes.tryEmit(stroke)
    }
}

val LocalDesktopKeyboard = staticCompositionLocalOf { DesktopKeyboard() }
