package io.github.beppe2880.opencodemobile.feature.chat

/**
 * Whether the platform can open a session folder outside the app (desktop file manager /
 * terminal emulator). The chat actions menu offers both only where this holds.
 */
internal expect val externalOpenSupported: Boolean

/** Opens [directory] in the system file manager; false when nothing handled it. */
internal expect fun openFolderExternally(directory: String): Boolean

/** Opens a terminal emulator with [directory] as its working folder; false when none is installed. */
internal expect fun openTerminalExternally(directory: String): Boolean
