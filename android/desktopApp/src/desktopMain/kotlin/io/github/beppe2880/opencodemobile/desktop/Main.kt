package io.github.beppe2880.opencodemobile.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.beppe2880.opencodemobile.OpenCodeApp
import io.github.beppe2880.opencodemobile.api.OpenCodeApiVersion
import io.github.beppe2880.opencodemobile.core.data.di.dataModule
import io.github.beppe2880.opencodemobile.core.domain.ServerRepository
import io.github.beppe2880.opencodemobile.core.domain.SettingsRepository
import io.github.beppe2880.opencodemobile.core.domain.UpdateInstaller
import io.github.beppe2880.opencodemobile.core.ui.platform.DesktopActions
import io.github.beppe2880.opencodemobile.core.ui.platform.DesktopKeyStroke
import io.github.beppe2880.opencodemobile.core.ui.platform.DesktopKeyboard
import io.github.beppe2880.opencodemobile.core.ui.platform.LocalDesktopActions
import io.github.beppe2880.opencodemobile.core.ui.platform.LocalDesktopKeyboard
import io.github.beppe2880.opencodemobile.core.ui.platform.LocalTerminalVisibility
import io.github.beppe2880.opencodemobile.core.ui.platform.LocalTitleBarSlot
import io.github.beppe2880.opencodemobile.core.ui.platform.TerminalVisibility
import io.github.beppe2880.opencodemobile.core.ui.platform.TitleBarSlot
import io.github.beppe2880.opencodemobile.core.ui.theme.OcTheme
import io.github.beppe2880.opencodemobile.core.ui.theme.isDark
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
import java.awt.Point
import java.awt.event.KeyEvent
import kotlin.math.roundToInt

/**
 * Updates are read from this fork's GitHub releases; the AppImage build downloads and swaps
 * in its own image (see DesktopUpdateInstaller), deb/rpm builds link to the release page.
 */
private val desktopUpdateModule = module { single<UpdateInstaller> { DesktopUpdateInstaller() } }

/**
 * The shared UI is sized for touch (48dp targets, phone densities). On a desktop display
 * that reads oversized, so everything (type, spacing, pane widths) scales down uniformly
 * relative to the system density; the window then fits more of the two-pane layout.
 */
private const val DESKTOP_DENSITY_SCALE = 0.85f

/** Ctrl+key combinations the shared shortcut handler owns (zoom's Q/±/0 are taken before these). */
private val SHORTCUT_KEYS = setOf(
    Key.B, Key.F, Key.K, Key.L, Key.N, Key.O, Key.P, Key.T, Key.W, Key.X,
    Key.Grave, Key.Comma, Key.Slash, Key.Tab,
    Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine, Key.Zero,
)

/** Keys that complete the Ctrl+X leader chord in the shared handler. */
private val LEADER_KEYS = setOf(
    Key.N, Key.L, Key.S, Key.T, Key.W,
    Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine, Key.Zero,
)

private val LETTER_KEYS = listOf(
    Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M,
    Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z,
)

private fun KeyEvent.toDesktopStroke(): DesktopKeyStroke? {
    val key = when (keyCode) {
        KeyEvent.VK_ESCAPE -> Key.Escape
        KeyEvent.VK_TAB -> Key.Tab
        KeyEvent.VK_COMMA -> Key.Comma
        KeyEvent.VK_SLASH -> Key.Slash
        KeyEvent.VK_BACK_QUOTE -> Key.Grave
        KeyEvent.VK_UP -> Key.DirectionUp
        KeyEvent.VK_DOWN -> Key.DirectionDown
        KeyEvent.VK_0 -> Key.Zero
        KeyEvent.VK_1 -> Key.One
        KeyEvent.VK_2 -> Key.Two
        KeyEvent.VK_3 -> Key.Three
        KeyEvent.VK_4 -> Key.Four
        KeyEvent.VK_5 -> Key.Five
        KeyEvent.VK_6 -> Key.Six
        KeyEvent.VK_7 -> Key.Seven
        KeyEvent.VK_8 -> Key.Eight
        KeyEvent.VK_9 -> Key.Nine
        in KeyEvent.VK_A..KeyEvent.VK_Z -> LETTER_KEYS[keyCode - KeyEvent.VK_A]
        else -> return null
    }
    return DesktopKeyStroke(
        key = key,
        ctrl = isControlDown,
        shift = isShiftDown,
        alt = isAltDown,
        meta = isMetaDown,
    )
}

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
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val version = System.getProperty("opencodeMobile.version") ?: "dev"
    val runningInAppImage = !System.getenv("APPIMAGE").isNullOrBlank()
    val appInfo = AppInfo(
        versionName = version,
        apiVersion = OpenCodeApiVersion.OPENCODE,
        updateTarget = UpdateTarget(releaseHasDownload = true, downloadsInApp = runningInAppImage),
    )
    val koin = startKoin { modules(dataModule, sharedModule(appInfo), desktopUpdateModule) }.koin
    val servers = koin.get<ServerRepository>()
    val settingsRepository = koin.get<SettingsRepository>()

    application {
        // The custom title bar lives outside OpenCodeApp's theme scope, so it repeats the
        // same inputs here to take the app's colors (see OpenCodeApp).
        val appSettings by settingsRepository.settings.collectAsState()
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
        val desktopKeyboard = remember { DesktopKeyboard() }
        // Actions the tray (and later, notifications) ask the shared app to perform, and
        // whether a terminal is showing (which makes the terminal own the keyboard).
        val desktopActions = remember { DesktopActions() }
        val terminalVisibility = remember { TerminalVisibility() }

        // The bundled app icon (same PNG the packaging uses): without it the window
        // shows the default JDK icon.
        val windowIcon = remember {
            runCatching {
                val bytes = object {}.javaClass.getResourceAsStream("/opencode-mobile.png")?.readBytes()
                bytes?.let { androidx.compose.ui.graphics.painter.BitmapPainter(Image.makeFromEncoded(it).toComposeImageBitmap()) }
            }.getOrNull()
        }
        // The settings store's own JVM preferences node (see PlatformDataModule): whether
        // the window carries the system's decorations is decided once at launch, so the
        // setting applies after a restart.
        val customDecorations = remember {
            runCatching {
                java.util.prefs.Preferences.userRoot().node("opencode-mobile/settings")
                    .getBoolean("custom_window_decorations", false)
            }.getOrDefault(false)
        }
        // The system tray: starts a new session or brings the window back without
        // hunting through open windows. No-ops where the desktop has no tray.
        if (windowIcon != null) {
            Tray(icon = windowIcon, tooltip = "OpenCode", onAction = { windowState.isMinimized = false }) {
                Item(text = "New session") { desktopActions.requestNewSession() }
                Item(text = "Show window") { windowState.isMinimized = false }
                Item(text = "Quit OpenCode") { exitApplication() }
            }
        }
        Window(
            onCloseRequest = ::exitApplication,
            title = "OpenCode",
            icon = windowIcon,
            state = windowState,
            decoration = if (customDecorations) {
                // Undecorated, but with the platform's own built-in resize strips.
                WindowDecoration.Undecorated(resizerThickness = 6.dp)
            } else {
                WindowDecoration.SystemDefault
            },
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
                // Every other desktop shortcut travels the same window-level route (see
                // DesktopKeyboard): the shared handler only saw keys while a text field
                // held focus before. Registered after the zoom keys above, which win.
                var leaderArmed = false
                val strokeDispatcher = KeyEventDispatcher { event ->
                    if (event.id != KeyEvent.KEY_PRESSED) {
                        false
                    } else if (terminalVisibility.open && !(event.isControlDown && event.keyCode == KeyEvent.VK_BACK_QUOTE)) {
                        // A terminal is showing and owns its keys; only Ctrl+` still toggles it closed.
                        leaderArmed = false
                        false
                    } else {
                        val stroke = event.toDesktopStroke()
                        if (stroke == null) {
                            leaderArmed = false
                            false
                        } else {
                            val leaderNext = leaderArmed
                            leaderArmed = stroke.ctrl && stroke.key == Key.X
                            val handled = when {
                                leaderNext -> stroke.key in LEADER_KEYS
                                stroke.ctrl && stroke.key in SHORTCUT_KEYS -> true
                                stroke.alt && (stroke.key == Key.DirectionDown || stroke.key == Key.DirectionUp) -> true
                                stroke.key == Key.Escape -> true
                                else -> false
                            }
                            if (handled) {
                                desktopKeyboard.send(stroke)
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
                KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(strokeDispatcher)
                onDispose {
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher)
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(strokeDispatcher)
                }
            }
            val density = LocalDensity.current
            // The session tabs draw into this slot inside the custom title bar (see
            // LocalTitleBarSlot); disabled unless the app's own decorations are on.
            val titleBarSlot = remember { TitleBarSlot(enabled = customDecorations) }
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density * densityScale, density.fontScale),
                    LocalTitleBarSlot provides titleBarSlot,
                    LocalDesktopKeyboard provides desktopKeyboard,
                    LocalDesktopActions provides desktopActions,
                    LocalTerminalVisibility provides terminalVisibility,
                ) {
                    Column(Modifier.fillMaxSize()) {
                        if (customDecorations) {
                            OcTheme(darkTheme = appSettings.theme.isDark(), openCodeTheme = appSettings.openCodeTheme) {
                                WindowTitleBar(window, windowState, windowIcon, titleBarSlot) { exitApplication() }
                            }
                        }
                        Box(Modifier.weight(1f)) {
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
                    if (customDecorations) {
                        // The app's own frame: a hairline border (the resize strips come
                        // built into WindowDecoration.Undecorated above).
                        OcTheme(darkTheme = appSettings.theme.isDark(), openCodeTheme = appSettings.openCodeTheme) {
                            Box(Modifier.fillMaxSize().border(1.dp, OcTheme.colors.borderMuted))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The app's own title bar (Settings → Appearance → Title bar and window frame): drag to move
 * the window, double-click to maximize or restore, with minimize, maximize and close buttons.
 * Labels stay in English like the window title — this module has no strings of its own.
 */
@Composable
private fun WindowTitleBar(
    window: java.awt.Window,
    state: WindowState,
    icon: Painter?,
    slot: TitleBarSlot,
    onClose: () -> Unit,
) {
    val colors = OcTheme.colors
    val maximized = state.placement == WindowPlacement.Maximized
    fun toggleMaximized() {
        // The WM animates its own maximize/restore; only fall back to Compose's
        // placement (no WM hints without a WM) when no WM answers.
        if (!NativeWindowControl.toggleMaximized(window)) {
            state.placement = if (maximized) WindowPlacement.Floating else WindowPlacement.Maximized
        }
    }
    LaunchedEffect(window) { NativeWindowControl.prewarm() }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(colors.bgDeep)
                .pointerInput(window) {
                    // Drag tracking in the initial pass in absolute screen coordinates:
                    // pointer positions are relative to the moving window, so deltas
                    // between them feed back and the window only follows halfway.
                    // Adding the window location back gives the cursor's screen point,
                    // which is stable as the window moves. Starts on the first move
                    // (no touch slop) and works from anywhere on the bar, tabs
                    // included — a press that does not move still clicks through to
                    // the tab under it. Releasing at a screen edge snaps like a
                    // decorated window (top maximizes, sides halve), and dragging
                    // out of maximized/tiled restores first.
                    val screenBounds = window.graphicsConfiguration.bounds
                    val insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(window.graphicsConfiguration)
                    val workX = screenBounds.x + insets.left
                    val workY = screenBounds.y + insets.top
                    val workWidth = screenBounds.width - insets.left - insets.right
                    val workHeight = screenBounds.height - insets.top - insets.bottom
                    val buttonsWidthPx = 138.dp.toPx()
                    var floatingBounds: java.awt.Rectangle? = null
                    var startLocation = Point()
                    var startScreen = Point()
                    var lastScreen = Point()
                    var dragging = false
                    var pressActive = false
                    // True once the WM has taken over this drag (see below). A handoff
                    // the WM ignores (it never moves the window) is retried once with
                    // the other EWMH source value, then the manual drag resumes — a
                    // sent client message alone proves nothing.
                    var nativeMove = false
                    var nativeSource = 0
                    var nativeSinceMs = 0L
                    var nativeStartLocation = Point()
                    var nativeStartScreen = Point()

                    fun tryNativeMove(scr: Point, source: Int): Boolean {
                        val handed = try {
                            NativeWindowControl.beginMove(window, scr.x, scr.y, source)
                        } catch (t: Throwable) {
                            false
                        }
                        if (handed) {
                            nativeMove = true
                            nativeSource = source
                            nativeSinceMs = System.currentTimeMillis()
                            nativeStartLocation = window.location
                            nativeStartScreen = scr
                        }
                        return handed
                    }
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: continue
                            when {
                                change.changedToDownIgnoreConsumed() -> {
                                    if (event.buttons.isPrimaryPressed && change.position.x <= size.width - buttonsWidthPx) {
                                        pressActive = true
                                        dragging = false
                                        nativeMove = false
                                        nativeSource = 0
                                        startLocation = window.location
                                        startScreen = Point(
                                            startLocation.x + change.position.x.roundToInt(),
                                            startLocation.y + change.position.y.roundToInt(),
                                        )
                                        lastScreen = startScreen
                                    }
                                }
                                event.type == PointerEventType.Release -> {
                                    // A WM-owned drag already snapped (or not) itself.
                                    if (pressActive && dragging && !nativeMove) {
                                        // Snap by where the cursor was released, not the
                                        // window's edge: a window wider than half the
                                        // screen would otherwise tile on any release.
                                        when {
                                            lastScreen.y <= workY + 8 -> {
                                                // Remember the floating bounds to restore when
                                                // dragging back out of the maximized state.
                                                if (state.placement != WindowPlacement.Maximized) floatingBounds = window.bounds
                                                state.placement = WindowPlacement.Maximized
                                                // Set the bounds too: the placement alone only
                                                // resizes through the window manager's hints.
                                                window.setBounds(workX, workY, workWidth, workHeight)
                                            }
                                            lastScreen.x <= workX + 8 -> {
                                                if (state.placement != WindowPlacement.Maximized) floatingBounds = window.bounds
                                                window.setBounds(workX, workY, workWidth / 2, workHeight)
                                            }
                                            lastScreen.x >= workX + workWidth - 8 -> {
                                                if (state.placement != WindowPlacement.Maximized) floatingBounds = window.bounds
                                                window.setBounds(workX + workWidth / 2, workY, workWidth - workWidth / 2, workHeight)
                                            }
                                            else -> floatingBounds = null
                                        }
                                        change.consume()
                                    }
                                    pressActive = false
                                    dragging = false
                                    nativeMove = false
                                    nativeSource = 0
                                }
                                pressActive -> {
                                    val locationNow = window.location
                                    val screen = Point(
                                        locationNow.x + change.position.x.roundToInt(),
                                        locationNow.y + change.position.y.roundToInt(),
                                    )
                                    lastScreen = screen
                                    if (nativeMove) {
                                        val travelled = kotlin.math.hypot(
                                            (screen.x - nativeStartScreen.x).toFloat(),
                                            (screen.y - nativeStartScreen.y).toFloat(),
                                        )
                                        val ignored = window.location == nativeStartLocation &&
                                            System.currentTimeMillis() - nativeSinceMs > 150 && travelled > 24f
                                        if (!ignored) {
                                            // The WM owns this drag; never fight it by hand.
                                            change.consume()
                                            continue
                                        }
                                        if (nativeSource == 1 && tryNativeMove(screen, 2)) {
                                            change.consume()
                                            continue
                                        }
                                        // Still ignored: resume manual dragging, re-anchored
                                        // at the current pointer so there is no jump.
                                        nativeMove = false
                                        nativeSource = 0
                                        startLocation = window.location
                                        startScreen = screen
                                    }
                                    if (!dragging) {
                                        val fromStartX = (screen.x - startScreen.x).toFloat()
                                        val fromStartY = (screen.y - startScreen.y).toFloat()
                                        if (kotlin.math.hypot(fromStartX, fromStartY) < 3f) continue
                                        dragging = true
                                        // Hand the move to the window manager (its snap
                                        // previews and animations included) when one is
                                        // there; the manual tracking below is the fallback
                                        // for WM-less sessions (headless tests).
                                        if (tryNativeMove(screen, 1)) {
                                            change.consume()
                                            continue
                                        }
                                        val maximizedNow = state.placement == WindowPlacement.Maximized
                                        val tiled = floatingBounds
                                        if (maximizedNow || tiled != null) {
                                            val fraction = if (maximizedNow) {
                                                (startScreen.x - workX).toFloat() / workWidth.coerceAtLeast(1)
                                            } else {
                                                (startScreen.x - startLocation.x).toFloat() / window.width.coerceAtLeast(1)
                                            }
                                            val yOffset = startScreen.y - startLocation.y
                                            if (maximizedNow) state.placement = WindowPlacement.Floating
                                            // Let the restore land, then re-anchor under the cursor.
                                            javax.swing.Timer(50) {
                                                if (tiled != null) window.setBounds(tiled)
                                                val restoredWidth = window.width.coerceAtLeast(1)
                                                val pointer = java.awt.MouseInfo.getPointerInfo().location
                                                startLocation = Point(
                                                    pointer.x - (restoredWidth * fraction).roundToInt(),
                                                    pointer.y - yOffset,
                                                )
                                                window.location = startLocation
                                                startScreen = pointer
                                                floatingBounds = null
                                            }.start()
                                        }
                                    }
                                    change.consume()
                                    window.location = Point(
                                        startLocation.x + (screen.x - startScreen.x),
                                        startLocation.y + (screen.y - startScreen.y),
                                    )
                                }
                            }
                        }
                    }
                }
                .pointerInput(state) {
                    detectTapGestures(onDoubleTap = { toggleMaximized() })
                }
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = "OpenCode",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textBase,
            )
            // The session tabs, when the shared navigation puts them here.
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                slot.content?.invoke()
            }
            TitleBarButton(label = "Minimize", onClick = { state.isMinimized = true }) {
                Box(Modifier.width(11.dp).height(1.5.dp).background(colors.textBase))
            }
            TitleBarButton(
                label = if (maximized) "Restore" else "Maximize",
                onClick = { toggleMaximized() },
            ) {
                if (maximized) {
                    Box(Modifier.size(14.dp)) {
                        Box(
                            Modifier.size(9.dp).align(Alignment.BottomStart).border(1.5.dp, colors.textBase),
                        )
                        Box(
                            Modifier.size(9.dp).align(Alignment.TopEnd).background(colors.bgDeep).border(1.5.dp, colors.textBase),
                        )
                    }
                } else {
                    Box(Modifier.size(10.dp).border(1.5.dp, colors.textBase))
                }
            }
            TitleBarButton(label = "Close", onClick = onClose, danger = true) { hovered ->
                Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    tint = if (hovered) Color.White else colors.textBase,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        // Separates the title bar (and the tabs inside it) from the content below,
        // in the same color as the app's other dividers: borderBase over the page
        // background. Composited explicitly because the translucent border color
        // rendered near-white at this seam (nothing opaque behind it).
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.borderBase.compositeOver(colors.bgBase)),
        )
    }
}

/** One caption button of [WindowTitleBar]: 46×40dp, hover highlight, red for Close. */
@Composable
private fun TitleBarButton(
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    content: @Composable (hovered: Boolean) -> Unit,
) {
    val colors = OcTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 40.dp)
            .background(
                when {
                    hovered && danger -> colors.danger.bg
                    hovered -> colors.layer04
                    else -> Color.Transparent
                },
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content(hovered)
    }
}
