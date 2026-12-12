package io.github.beppe2880.opencodemobile.core.data.events

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A desktop window that exists is visible; there is no background state to report. */
internal class DesktopVisibility : AppVisibility {
    override val isVisible: Flow<Boolean> = flowOf(true)
}

/** Desktop networking is left to the OS: a broken monitor must not block connecting anyway. */
internal class OnlineNetworkMonitor : NetworkMonitor {
    override val connected: Flow<Boolean> = flowOf(true)
}
