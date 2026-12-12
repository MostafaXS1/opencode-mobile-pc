package io.github.beppe2880.opencodemobile.core.data.di

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import io.github.beppe2880.opencodemobile.core.data.DesktopPaths
import io.github.beppe2880.opencodemobile.core.data.cache.FileMediaCache
import io.github.beppe2880.opencodemobile.core.data.cache.cacheDatabase
import io.github.beppe2880.opencodemobile.core.data.events.AppVisibility
import io.github.beppe2880.opencodemobile.core.data.events.DesktopVisibility
import io.github.beppe2880.opencodemobile.core.data.events.NetworkMonitor
import io.github.beppe2880.opencodemobile.core.data.events.OnlineNetworkMonitor
import io.github.beppe2880.opencodemobile.core.data.integration.OAuthPlatform
import io.github.beppe2880.opencodemobile.core.data.integration.UnsupportedOAuthPlatform
import io.github.beppe2880.opencodemobile.core.data.lock.DesktopLockNetworks
import io.github.beppe2880.opencodemobile.core.data.lock.LockNetworks
import io.github.beppe2880.opencodemobile.core.data.lock.ScreenState
import io.github.beppe2880.opencodemobile.core.data.server.DesktopLanDiscovery
import io.github.beppe2880.opencodemobile.core.data.server.FileServerStore
import io.github.beppe2880.opencodemobile.core.data.server.LocalNetworks
import io.github.beppe2880.opencodemobile.core.data.server.ServerStore
import io.github.beppe2880.opencodemobile.core.data.share.MemoryShareStore
import io.github.beppe2880.opencodemobile.core.data.share.ShareStore
import io.github.beppe2880.opencodemobile.core.data.stt.JvmVoiceRecorder
import io.github.beppe2880.opencodemobile.core.domain.ServerDiscovery
import io.github.beppe2880.opencodemobile.core.domain.VoiceRecorder
import io.github.beppe2880.opencodemobile.core.network.OpenCodeClientFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module
import java.io.File
import java.util.prefs.Preferences

/** One JVM preferences node per store, under the app's own root. */
private fun preferencesNode(name: String): Preferences =
    Preferences.userRoot().node("opencode-mobile/$name")

/** The desktop screen never turns off on its own: the app visibility already reports it. */
private class AlwaysOnScreen : ScreenState {
    override val on: Flow<Boolean> = flowOf(true)
}

internal actual val platformDataModule: Module = module {
    single<OAuthPlatform> { UnsupportedOAuthPlatform() }
    single { OpenCodeClientFactory(debugLogging = false) }
    single<ServerStore> { FileServerStore(File(DesktopPaths.configDir, "servers.properties")) }
    single<AppVisibility> { DesktopVisibility() }
    single<ScreenState> { AlwaysOnScreen() }
    single { cacheDatabase() }
    single(MediaCacheDir) { File(DesktopPaths.cacheDir, FileMediaCache.DIRECTORY).absolutePath }
    single<LockNetworks> { DesktopLockNetworks() }
    single { DesktopLanDiscovery() } binds arrayOf(ServerDiscovery::class, LocalNetworks::class)
    single<NetworkMonitor> { OnlineNetworkMonitor() }
    single<Settings>(SettingsStore) { PreferencesSettings(preferencesNode("settings")) }
    // Nothing can be shared to the desktop app yet, as on iOS.
    single<ShareStore> { MemoryShareStore() }
    single<Settings>(DraftsStore) { PreferencesSettings(preferencesNode("drafts")) }
    // Speech-to-text API keys: a JVM preferences node only this user can read, like the keystores.
    single<Settings>(SttKeysStore) { PreferencesSettings(preferencesNode("stt-keys")) }
    single<VoiceRecorder> { JvmVoiceRecorder() }
}
