package io.github.beppe2880.opencodemobile.core.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.beppe2880.opencodemobile.core.ui.platform.CefRuntime
import io.github.beppe2880.opencodemobile.core.ui.resources.Res
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.cef.browser.CefBrowser
import javax.swing.SwingUtilities
import kotlin.time.Duration.Companion.seconds

/** An offscreen Chromium browser showing the bundled Mermaid page, like the mobile WebViews. */
@Composable
internal actual fun rememberMermaidRenderer(): MermaidRenderer =
    remember { sharedMermaidRenderer(Res.getUri(MERMAID_PAGE)) { uri, listener -> DesktopMermaidPage(uri, listener) } }

private const val BRIDGE = CefRuntime.BRIDGE_QUERY_JS + """
window.OcMermaid = {
  ready() { ocQuery("ready"); },
  done(id, png, scale) { ocQuery("done", id, png, scale); },
  fail(id, message) { ocQuery("fail", id, message); },
};
"""

private class DesktopMermaidPage(
    private val uri: String,
    private val listener: MermaidPageListener,
) : MermaidPage {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var browser: CefBrowser? = null

    /** Chromium could not start: scripts fail immediately instead of timing out. */
    @Volatile
    private var failed = false

    private val pending = mutableListOf<String>()

    init {
        if (CefRuntime.ensureClient() == null) {
            failed = true
        } else {
            scope.launch {
                val ready = withTimeoutOrNull(10.seconds) { CefRuntime.ready.first { it } } != null
                SwingUtilities.invokeLater {
                    if (ready) createBrowser() else failed = true
                }
            }
        }
    }

    private fun createBrowser() {
        val created = CefRuntime.createBrowser(
            url = CefRuntime.pageUrl(uri),
            offscreen = true,
            bridgeScript = BRIDGE,
            onMessage = ::onBridgeMessage,
        )
        if (created == null) {
            failed = true
            return
        }
        browser = created
        val queued = synchronized(pending) { pending.toList().also { pending.clear() } }
        queued.forEach { script -> execute(script) }
    }

    override fun evaluate(script: String) {
        when {
            failed -> listener.onFail(script.requestId(), "Mermaid is not available on this system")
            browser != null -> execute(script)
            else -> synchronized(pending) { pending.add(script) }
        }
    }

    private fun execute(script: String) {
        val target = browser ?: return
        SwingUtilities.invokeLater {
            runCatching { target.mainFrame.executeJavaScript(script, CefRuntime.pageUrl(uri), 0) }
        }
    }

    private fun onBridgeMessage(request: String) {
        val (type, fields) = CefRuntime.parseBridge(request)
        SwingUtilities.invokeLater {
            when (type) {
                "ready" -> listener.onReady()
                "done" -> if (fields.size >= 3) listener.onDone(fields[0], fields[1], fields[2])
                "fail" -> listener.onFail(fields.getOrElse(0) { "" }, fields.getOrElse(1) { "" })
            }
        }
    }

    override fun destroy() {
        scope.cancel()
        browser?.let { target ->
            CefRuntime.unregister(target)
            SwingUtilities.invokeLater { runCatching { target.close(true) } }
        }
        browser = null
    }

    private fun String.requestId(): String = Regex("\"(\\d+)\"").find(this)?.groupValues?.get(1).orEmpty()
}
