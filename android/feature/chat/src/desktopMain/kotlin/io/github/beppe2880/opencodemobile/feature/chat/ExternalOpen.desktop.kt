package io.github.beppe2880.opencodemobile.feature.chat

import java.io.File

internal actual val externalOpenSupported: Boolean = true

internal actual fun openFolderExternally(directory: String): Boolean =
    runCatching {
        ProcessBuilder("xdg-open", directory).redirectErrorStream(true).start()
        true
    }.getOrDefault(false)

internal actual fun openTerminalExternally(directory: String): Boolean {
    val folder = File(directory)
    if (!folder.isDirectory) return false
    val terminal = TERMINALS.firstNotNullOfOrNull { name ->
        System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .firstOrNull { File(it, name).canExecute() }
            ?.let { name }
    } ?: return false
    return runCatching {
        ProcessBuilder(terminal).directory(folder).redirectErrorStream(true).start()
        true
    }.getOrDefault(false)
}

/** Terminal emulators worth trying, in order, by executable name on the PATH. */
private val TERMINALS = listOf(
    "xterm",
    "gnome-terminal",
    "konsole",
    "alacritty",
    "kitty",
    "wezterm",
    "foot",
    "xfce4-terminal",
    "st",
)
