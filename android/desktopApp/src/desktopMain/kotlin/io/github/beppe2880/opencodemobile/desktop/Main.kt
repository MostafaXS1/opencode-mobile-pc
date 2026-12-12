package io.github.beppe2880.opencodemobile.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.beppe2880.opencodemobile.OpenCodeApp
import io.github.beppe2880.opencodemobile.api.OpenCodeApiVersion
import io.github.beppe2880.opencodemobile.core.data.di.dataModule
import io.github.beppe2880.opencodemobile.core.domain.NoUpdateInstaller
import io.github.beppe2880.opencodemobile.core.domain.ServerRepository
import io.github.beppe2880.opencodemobile.core.domain.UpdateInstaller
import io.github.beppe2880.opencodemobile.feature.settings.AppInfo
import io.github.beppe2880.opencodemobile.feature.settings.update.UpdateTarget
import io.github.beppe2880.opencodemobile.sharedModule
import org.jetbrains.skia.Image
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.Component
import java.awt.Dimension
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent

/** Desktop updates do not download themselves yet: the notice only links the release notes. */
private val desktopUpdateModule = module { single<UpdateInstaller> { NoUpdateInstaller } }

/**
 * The shared UI is sized for touch (48dp targets, phone densities). On a desktop display
 * that reads oversized, so everything (type, spacing, pane widths) scales down uniformly
 * relative to the system density; the window then fits more of the two-pane layout.
 */
private const val DESKTOP_DENSITY_SCALE = 0.85f

/** Whether the embedded Chromium (terminal/Mermaid) currently holds keyboard focus. */
private fun cefHasFocus(): Boolean {
    var component: Component? = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
    while (component != null) {
        if (component.javaClass.name.contains("cef", ignoreCase = true)) return true
        component = component.parent
    }
    return false
}

/**
 * Desktop entry point, the counterpart of the Android `MainActivity` and of
 * `MainViewController()` on iOS: starts Koin once and hosts the shared [OpenCodeApp]
 * shell in a window. On first launch it first connects to the OpenCode installed on
 * this machine ([LocalOpencodeConnector]); Linux packaging (AppImage included) is
 * `build-appimage.sh`.
 */
fun main() {
    val version = System.getProperty("opencodeMobile.version") ?: "dev"
    val appInfo = AppInfo(
        versionName = version,
        apiVersion = OpenCodeApiVersion.OPENCODE,
        updateTarget = UpdateTarget(releaseHasDownload = false),
    )
    val koin = startKoin { modules(dataModule, sharedModule(appInfo), desktopUpdateModule) }.koin
    val servers = koin.get<ServerRepository>()

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        // Null until the local-OpenCode attempt finished (connected or gave up).
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            LocalOpencodeConnector(servers).connectIfNeeded()
            ready = true
        }
        // Ctrl plus/minus/0 scale the whole UI around the desktop default, persisted
        // like the settings stores (JVM preferences matched by node name).
        val prefs = remember { java.util.prefs.Preferences.userRoot().node("opencode-mobile") }
        var densityScale by remember { mutableFloatStateOf(prefs.getFloat("densityScale", DESKTOP_DENSITY_SCALE)) }
        fun setDensityScale(value: Float) {
            densityScale = value.coerceIn(0.6f, 1.6f)
            prefs.putFloat("densityScale", densityScale)
        }

        val exitApp: () -> Unit = { exitApplication() }

        // The bundled app icon (same PNG the packaging uses): without it the window
        // shows the default JDK icon.
        val windowIcon = remember {
            runCatching {
                val bytes = object {}.javaClass.getResourceAsStream("/opencode-mobile.png")?.readBytes()
                bytes?.let { androidx.compose.ui.graphics.painter.BitmapPainter(Image.makeFromEncoded(it).toComposeImageBitmap()) }
            }.getOrNull()
        }
        Window(
            onCloseRequest = ::exitApplication,
            title = "OpenCode",
            icon = windowIcon,
            state = windowState,
        ) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(960, 620) }
            // Ctrl+plus/minus/0 zoom and Ctrl+Q quit, whatever holds Compose focus: key
            // preview handlers only fire while a text field is focused, so these go through
            // an AWT dispatcher instead (the CEF terminal keeps its keys, see below).
            DisposableEffect(Unit) {
                val dispatcher = KeyEventDispatcher { event ->
                    if (event.id != KeyEvent.KEY_PRESSED || !event.isControlDown || event.isAltDown || event.isMetaDown) {
                        false
                    } else if (cefHasFocus()) {
                        false
                    } else when (event.keyCode) {
                        KeyEvent.VK_Q -> {
                            exitApp()
                            true
                        }
                        KeyEvent.VK_PLUS, KeyEvent.VK_EQUALS -> {
                            setDensityScale(densityScale + 0.05f)
                            true
                        }
                        KeyEvent.VK_MINUS -> {
                            setDensityScale(densityScale - 0.05f)
                            true
                        }
                        KeyEvent.VK_0 -> {
                            setDensityScale(DESKTOP_DENSITY_SCALE)
                            true
                        }
                        else -> false
                    }
                }
                KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher)
                onDispose {
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher)
                }
            }
            val density = LocalDensity.current
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density * densityScale, density.fontScale),
                ) {
                    if (ready) {
                        OpenCodeApp()
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
