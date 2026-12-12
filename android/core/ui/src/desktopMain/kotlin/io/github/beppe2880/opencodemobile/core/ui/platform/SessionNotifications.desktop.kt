package io.github.beppe2880.opencodemobile.core.ui.platform

// No background monitor on desktop yet: session notifications stay hidden, as on iOS.
actual val sessionNotificationsSupported: Boolean = false
