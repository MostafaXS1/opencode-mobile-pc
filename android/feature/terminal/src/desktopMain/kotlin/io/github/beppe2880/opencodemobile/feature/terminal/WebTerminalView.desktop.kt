package io.github.beppe2880.opencodemobile.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import io.github.beppe2880.opencodemobile.core.ui.platform.CefRuntime
import io.github.beppe2880.opencodemobile.core.ui.platform.rememberTextClipboard
import io.github.beppe2880.opencodemobile.core.ui.theme.OcTheme
import kotlinx.coroutines.launch
import org.cef.browser.CefBrowser
import java.awt.AWTEvent
import java.awt.BorderLayout
import java.awt.event.AWTEventListener
import java.awt.event.KeyEvent
import javax.swing.JPanel
import javax.swing.SwingUtilities

/** The page's `OcTerminal` bridge over `cefQuery` messages (the iOS bridge, for Chromium). */
private fun terminalBridge(fontBase64: String): String = CefRuntime.BRIDGE_QUERY_JS + """
window.__ocFont = "$fontBase64";
window.OcTerminal = {
  ready() { ocQuery("ready"); },
  input(d) { ocQuery("input", d); },
  resize(c, r) { ocQuery("resize", c, r); },
  modifiersUsed() { ocQuery("modifiersUsed"); },
  selectionChanged(active, top) { ocQuery("selectionChanged", active, top); },
  selectionAvailable(available) { ocQuery("selectionAvailable", available); },
  selectionPicking(picking) { ocQuery("selectionPicking", picking); },
  copy(d) { ocQuery("copy", d); },
  font() { return window.__ocFont || ""; },
};
"""

/**
 * xterm.js in a Chromium browser (JCEF) embedded in a Swing panel, like the WebView on
 * Android and the WKWebView on iOS. Until Chromium is ready (or unavailable) the surface
 * stays an empty themed box.
 */
@Composable
internal actual fun PlatformTerminalView(
    surface: WebSurface,
    page: TerminalPage,
    openKeyboard: Boolean,
    onSelectionChanged: (active: Boolean, toolbarAtTop: Boolean) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier,
) {
    val ready by CefRuntime.ready.collectAsState()
    LaunchedEffect(Unit) { CefRuntime.ensureClient() }
    if (!ready) {
        Box(modifier.background(OcTheme.colors.bgBase))
        return
    }

    var browser by remember { mutableStateOf<CefBrowser?>(null) }
    val selectionChanged = rememberUpdatedState(onSelectionChanged)
    val copy = rememberUpdatedState(onCopy)
    val bridgePage = remember {
        object : WebTerminalPage {
            override fun call(function: String, vararg arguments: String) {
                val target = browser ?: return
                SwingUtilities.invokeLater {
                    runCatching {
                        target.mainFrame.executeJavaScript(
                            "window.oc.$function(${arguments.joinToString(",")})",
                            target.url,
                            0,
                        )
                    }
                }
            }
        }
    }
    val terminalFocus = remember { FocusRequester() }
    var containerFocused by remember { mutableStateOf(false) }
    val onMessage = remember(surface, bridgePage) {
        { request: String ->
            val (type, fields) = CefRuntime.parseBridge(request)
            SwingUtilities.invokeLater {
                when (type) {
                    "ready" -> {
                        surface.attach(bridgePage)
                        // Give the browser canvas keyboard focus so Chromium (and xterm.js,
                        // which focuses its textarea on mousedown) receives real keystrokes
                        // natively. The Compose container and toolkit forwarding below are
                        // fallbacks for when the canvas does not hold focus.
                        SwingUtilities.invokeLater {
                            runCatching { browser?.uiComponent?.requestFocusInWindow() }
                        }
                    }
                    "input" -> fields.getOrNull(0)?.let(surface::onInput)
                    "resize" -> {
                        val columns = fields.getOrNull(0)?.toIntOrNull()
                        val rows = fields.getOrNull(1)?.toIntOrNull()
                        if (columns != null && rows != null) surface.onPageResize(columns, rows)
                    }
                    "modifiersUsed" -> surface.onPageModifiersUsed()
                    "selectionChanged" -> selectionChanged.value(
                        fields.getOrNull(0) == "true",
                        fields.getOrNull(1) == "true",
                    )
                    "selectionAvailable" -> surface.onPageSelectionAvailable(fields.getOrNull(0) == "true")
                    "selectionPicking" -> surface.onPageSelectionPicking(fields.getOrNull(0) == "true")
                    "copy" -> fields.getOrNull(0)?.let(copy.value)
                }
            }
        }
    }

    val panel = remember { TerminalPanel() }
    DisposableEffect(panel) {
        onDispose {
            surface.detach(bridgePage)
            browser?.let { created ->
                CefRuntime.unregister(created)
                SwingUtilities.invokeLater { runCatching { created.close(true) } }
            }
            browser = null
            SwingUtilities.invokeLater { panel.removeAll() }
        }
    }
    // Typed keys reach the shell through whichever window holds keyboard focus: the
    // native CEF window gets them itself, and when the Compose window has focus
    // instead (the usual case on Wayland, where the CEF surface never takes it),
    // the focusable container below forwards them. Only the focused window ever
    // generates an event, so nothing is delivered twice.
    val clipboard = rememberTextClipboard()
    val keyScope = rememberCoroutineScope()
    val browserState = rememberUpdatedState(browser)

    // Toolkit-level listener: receives every AWT key event in the app while the
    // terminal is shown, whoever the focus owner is. Skipped while the container
    // itself is focused (its onKeyEvent above forwards those) and while the CEF
    // canvas holds focus (Chromium receives those keys itself), so no key is ever
    // delivered twice. On Wayland, where Compose keys bypass AWT entirely, the
    // container path is the one that fires.
    DisposableEffect(surface) {
        val listener = AWTEventListener { event ->
            val keyEvent = event as? KeyEvent ?: return@AWTEventListener
            if (containerFocused) return@AWTEventListener
            // The CEF canvas is the event's source when it holds focus: Chromium
            // already got the key, forwarding it again would type everything twice.
            var source: java.awt.Component? = keyEvent.source as? java.awt.Component
            val cefComponent = browserState.value?.uiComponent
            while (source != null && source !== cefComponent) source = source.parent
            if (source != null) return@AWTEventListener
            if (keyEvent.id == KeyEvent.KEY_PRESSED && keyEvent.isControlDown && keyEvent.keyCode == KeyEvent.VK_V) {
                keyScope.launch { clipboard.getText()?.let(surface::onInput) }
            } else {
                awtTerminalInput(keyEvent)?.let { text ->
                    SwingUtilities.invokeLater { surface.onInput(text) }
                }
            }
        }
        val toolkit = java.awt.Toolkit.getDefaultToolkit()
        toolkit.addAWTEventListener(listener, AWTEvent.KEY_EVENT_MASK)
        onDispose { toolkit.removeAWTEventListener(listener) }
    }

    Box(
        modifier
            .focusRequester(terminalFocus)
            .focusable()
            .onFocusChanged { containerFocused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (event.isCtrlPressed && !event.isMetaPressed && event.key == Key.V) {
                    keyScope.launch { clipboard.getText()?.let(surface::onInput) }
                    true
                } else {
                    terminalInput(event)?.let {
                        surface.onInput(it)
                        true
                    } ?: false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent().type == PointerEventType.Press) {
                            runCatching { terminalFocus.requestFocus() }
                        }
                    }
                }
            },
    ) {
        SwingPanel(
            factory = {
                panel.apply {
                    val created = CefRuntime.createBrowser(
                        url = CefRuntime.pageUrl(page.uri),
                        offscreen = false,
                        bridgeScript = terminalBridge(page.fontBase64),
                        onMessage = onMessage,
                    )
                    browser = created
                    if (created != null) {
                        // The browser canvas is focusable and takes keyboard focus:
                        // Chromium delivers keystrokes to xterm.js exactly like a
                        // browser tab would. (Keeping it non-focusable starved the
                        // terminal of input on real desktops, where neither the
                        // Compose container nor AWT forwarding reliably sees keys.)
                        created.uiComponent.isFocusable = true
                        created.uiComponent.addMouseListener(
                            object : java.awt.event.MouseAdapter() {
                                override fun mousePressed(e: java.awt.event.MouseEvent) {
                                    created.uiComponent.requestFocusInWindow()
                                }
                            },
                        )
                        add(created.uiComponent, BorderLayout.CENTER)
                        validate()
                        isFocusable = true
                        SwingUtilities.invokeLater { created.uiComponent.requestFocusInWindow() }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The terminal bytes for a Compose key event, or null for keys the shell ignores. */
private fun terminalInput(event: androidx.compose.ui.input.key.KeyEvent): String? = when (event.key) {
    Key.Enter, Key.NumPadEnter -> "\r"
    Key.Backspace -> "\u007f"
    Key.Tab -> if (event.isShiftPressed) "\u001b[Z" else "\t"
    Key.Escape -> "\u001b"
    Key.DirectionUp -> "\u001b[A"
    Key.DirectionDown -> "\u001b[B"
    Key.DirectionRight -> "\u001b[C"
    Key.DirectionLeft -> "\u001b[D"
    Key.MoveHome -> "\u001b[H"
    Key.MoveEnd -> "\u001b[F"
    Key.Delete -> "\u001b[3~"
    Key.PageUp -> "\u001b[5~"
    Key.PageDown -> "\u001b[6~"
    else -> {
        val codePoint = event.utf16CodePoint
        when {
            // Ctrl+letter arrives as the control code itself.
            event.isCtrlPressed && !event.isMetaPressed && codePoint in 1..31 ->
                String(Character.toChars(codePoint))

            event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed && codePoint >= 0x20 ->
                "\u001b" + String(Character.toChars(codePoint))

            !event.isCtrlPressed && !event.isMetaPressed && codePoint >= 0x20 ->
                String(Character.toChars(codePoint))

            else -> null
        }
    }
}

/**
 * The terminal bytes for an AWT key event, or null for keys the shell ignores here.
 * Printables, Enter, Backspace and Tab arrive as KEY_TYPED; navigation keys only as
 * KEY_PRESSED, so each key is forwarded exactly once. Ctrl+letter typed events carry
 * the control code: the shell's own (A, C, D, E, L, R, U) are forwarded, the app
 * shortcuts' (T, N, L/K, W, comma…) are left to Compose.
 */
private fun awtTerminalInput(event: KeyEvent): String? = when (event.id) {
    KeyEvent.KEY_TYPED -> {
        val c = event.keyChar
        when {
            c == '\n' || c == '\r' -> "\r"
            c == '\b' || c == '\u007f' -> "\u007f"
            // Ctrl+V paste is handled on KEY_PRESSED; skip its typed control char.
            event.isControlDown && c.code == 22 -> null
            event.isControlDown && c.code in SHELL_CTRL_CODES -> c.toString()
            event.isControlDown -> null
            c.code >= 0x20 && c != KeyEvent.CHAR_UNDEFINED -> c.toString()
            else -> null
        }
    }

    KeyEvent.KEY_PRESSED -> when (event.keyCode) {
        KeyEvent.VK_UP -> "\u001b[A"
        KeyEvent.VK_DOWN -> "\u001b[B"
        KeyEvent.VK_RIGHT -> "\u001b[C"
        KeyEvent.VK_LEFT -> "\u001b[D"
        KeyEvent.VK_HOME -> "\u001b[H"
        KeyEvent.VK_END -> "\u001b[F"
        KeyEvent.VK_DELETE -> "\u001b[3~"
        KeyEvent.VK_PAGE_UP -> "\u001b[5~"
        KeyEvent.VK_PAGE_DOWN -> "\u001b[6~"
        KeyEvent.VK_ESCAPE -> "\u001b"
        else -> null // Printables, Enter, Backspace and Tab arrive as KEY_TYPED.
    }

    else -> null
}

/** Ctrl+letter control codes the shell itself consumes (A, C, D, E, L, R, U). */
private val SHELL_CTRL_CODES: Set<Int> = setOf(1, 3, 4, 5, 12, 18, 21)

/**
 * Hosts the browser component. Suppresses `invalidate()` once being removed: Compose
 * disposes its Skia layer before AWT removal reaches the browser, whose cleanup would
 * otherwise invalidate back into the disposed interop layer and crash on shutdown.
 */
private class TerminalPanel : JPanel(BorderLayout()) {

    @Volatile
    private var removing = false

    override fun removeNotify() {
        removing = true
        super.removeNotify()
    }

    override fun invalidate() {
        if (!removing) super.invalidate()
    }
}
