package io.github.beppe2880.opencodemobile.core.ui.platform

/**
 * Whether this is the desktop app (windowed, keyboard-first): touch-sized affordances
 * shrink and touch-only chrome (the terminal key bar) hides there, and keyboard
 * shortcuts are offered. False on Android and iOS.
 */
expect val desktopFormFactor: Boolean
