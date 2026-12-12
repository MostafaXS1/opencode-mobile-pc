package io.github.beppe2880.opencodemobile.core.ui.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter
import org.cef.CefApp
import org.cef.CefClient
import org.cef.CefSettings
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefMessageRouter
import org.cef.callback.CefCallback
import org.cef.callback.CefSchemeHandlerFactory
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefMessageRouterHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.encoding.Base64

/**
 * The process-wide JCEF (Chromium) runtime for the desktop web views: the terminal
 * (xterm.js) and the Mermaid renderer page, which are WebViews on Android and iOS.
 * One [CefApp] and client serve every browser; each browser registers a bridge script
 * and a message handler keyed by its CEF identifier. The script is inlined into the served
 * page HTML (see [requestHandler]) so it exists before any page script runs — the pages
 * capture their bridge object as soon as they load, and a load-start `executeJavaScript`
 * races them. Any failure leaves [ready] false and callers fall back to their
 * no-web-view behavior.
 */
object CefRuntime {

    private val mutableReady = MutableStateFlow(false)

    /** Whether the Chromium application finished initializing. */
    val ready: StateFlow<Boolean> = mutableReady

    @Volatile
    private var client: CefClient? = null

    /** Whether the background startup thread is already running. */
    @Volatile
    private var starting = false

    /** Bridge scripts by browser identifier, injected into the main frame at load start. */
    private val scripts = ConcurrentHashMap<Int, String>()

    /** Message handlers by browser identifier, called on a CEF thread. */
    private val handlers = ConcurrentHashMap<Int, (String) -> Unit>()

    /**
     * The same handlers by page URL (see [scriptsByUrl]): a page can post its first
     * message before the identifier-keyed registration below has run.
     */
    private val handlersByUrl = ConcurrentHashMap<String, (String) -> Unit>()

    /** Script of the browser being created, claimed by its first load start. */
    @Volatile
    private var pendingScript: String? = null

    /**
     * Bridge scripts by page URL, for the inlining resource handler. Keyed by URL (and
     * registered before the browser is created) because the identifier-keyed maps are only
     * known after creation, while the page request can arrive before that assignment runs.
     * Entries are kept for the process lifetime: pages are few and shared between browsers.
     */
    private val scriptsByUrl = ConcurrentHashMap<String, String>()

    /**
     * Serves a browser's page with its bridge script inlined into the head; every other
     * request (the page's own scripts and styles) falls through to CEF's file handling.
     */
    private val requestHandler = object : CefRequestHandlerAdapter() {
        override fun getResourceRequestHandler(
            browser: CefBrowser,
            frame: CefFrame,
            request: CefRequest,
            isNavigation: Boolean,
            isDownload: Boolean,
            requestInitiator: String,
            disableDefaultHandling: BoolRef,
        ): CefResourceRequestHandler? {
            if (!frame.isMain) return null
            val script = scriptsByUrl[urlKey(request.url)] ?: return null
            System.err.println("I/CefRuntime: inlining bridge into ${request.url}")
            val html = runCatching { File(URI(request.url)).readText() }.getOrNull() ?: return null
            val headEnd = Regex("<head\\s*>", RegexOption.IGNORE_CASE).find(html)?.range?.last
            val injected = if (headEnd == null) {
                html
            } else {
                html.substring(0, headEnd + 1) + "<script>$script</script>" + html.substring(headEnd + 1)
            }
            val page = PageResourceHandler(injected.toByteArray(Charsets.UTF_8))
            return object : CefResourceRequestHandlerAdapter() {
                override fun getResourceHandler(
                    browser: CefBrowser,
                    frame: CefFrame,
                    request: CefRequest,
                ): CefResourceHandler = page
            }
        }
    }

    private val loadHandler = object : CefLoadHandlerAdapter() {
        override fun onLoadStart(browser: CefBrowser, frame: CefFrame, transition: CefRequest.TransitionType) {
            if (!frame.isMain) return
            val script = scripts[browser.identifier] ?: pendingScript ?: return
            if (!scripts.containsKey(browser.identifier)) {
                scripts[browser.identifier] = script
                pendingScript = null
            }
            runCatching { frame.executeJavaScript(script, browser.url, 0) }
        }

        override fun onLoadEnd(browser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
            if (frame.isMain) System.err.println("I/CefRuntime: loaded ${browser.url} status=$httpStatusCode")
        }

        override fun onLoadError(
            browser: CefBrowser,
            frame: CefFrame,
            errorCode: CefLoadHandler.ErrorCode,
            errorText: String,
            failedUrl: String,
        ) {
            System.err.println("W/CefRuntime: load error $errorCode $errorText $failedUrl")
        }
    }

    /** Forwards page console errors to stderr: the bundled pages log nothing on success. */
    private val displayHandler = object : CefDisplayHandlerAdapter() {
        override fun onConsoleMessage(
            browser: CefBrowser,
            level: CefSettings.LogSeverity,
            message: String,
            source: String,
            line: Int,
        ): Boolean {
            System.err.println("I/CefConsole[$level]: $message ($source:$line)")
            return true
        }
    }

    private val messageHandler = object : CefMessageRouterHandlerAdapter() {
        override fun onQuery(
            browser: CefBrowser,
            frame: CefFrame,
            queryId: Long,
            request: String,
            persistent: Boolean,
            callback: org.cef.callback.CefQueryCallback,
        ): Boolean {
            val handler = handlers[browser.identifier] ?: handlersByUrl[urlKey(frame.url)]
            if (handler == null) {
                System.err.println("W/CefRuntime: query with no handler: ${request.take(40)}")
                return false
            }
            handler(request)
            callback.success("")
            return true
        }
    }

    /**
     * Starts Chromium once on a background thread (the first run downloads the native
     * bundle through FriWi's builder) and returns its client once built, or null while
     * starting. Callers gate on [ready]; a failed start clears the flag so a later call retries.
     */
    fun ensureClient(): CefClient? {
        client?.let { return it }
        synchronized(this) {
            if (client != null || starting) return client
            starting = true
        }
        Thread(::initCef, "cef-init").start()
        return null
    }

    private fun initCef() {
        try {
            val builder = CefAppBuilder()
            builder.setInstallDir(File(cefCacheDir(), "install"))
            builder.addJcefArgs(*CEF_ARGS)
            builder.cefSettings.apply {
                windowless_rendering_enabled = true
                command_line_args_disabled = false
                cache_path = File(cefCacheDir(), "cache").absolutePath
            }
            builder.setAppHandler(object : MavenCefAppHandlerAdapter() {
                override fun onContextInitialized() {
                    mutableReady.value = true
                }

                override fun stateHasChanged(state: CefApp.CefAppState) {
                    if (state.toString() == "TERMINATED") mutableReady.value = false
                }
            })
            val app = builder.build()
            val created = app.createClient()
            created.addMessageRouter(CefMessageRouter.create(messageHandler))
            created.addLoadHandler(loadHandler)
            created.addRequestHandler(requestHandler)
            created.addDisplayHandler(displayHandler)
            synchronized(this) { client = created }
            if (CefApp.getState().toString() == "READY") mutableReady.value = true
        } catch (t: Throwable) {
            System.err.println("W/CefRuntime: Chromium unavailable: ${t::class.simpleName}")
            synchronized(this) { starting = false }
        }
    }

    /**
     * Creates a browser for [url] whose main frame gets [bridgeScript] at load start and
     * whose `cefQuery` messages go to [onMessage] (on a CEF thread). [offscreen] browsers
     * render without a component (Mermaid); windowed ones expose `uiComponent` (terminal).
     */
    @Synchronized
    fun createBrowser(url: String, offscreen: Boolean, bridgeScript: String, onMessage: (String) -> Unit): CefBrowser? {
        val cefClient = ensureClient() ?: return null
        return try {
            pendingScript = bridgeScript
            scriptsByUrl[urlKey(url)] = bridgeScript
            handlersByUrl[urlKey(url)] = onMessage
            val browser = cefClient.createBrowser(url, offscreen, false)
            scripts[browser.identifier] = bridgeScript
            handlers[browser.identifier] = onMessage
            browser
        } catch (t: Throwable) {
            pendingScript = null
            System.err.println("W/CefRuntime: Browser creation failed: ${t::class.simpleName}")
            null
        }
    }

    /** Drops a closed browser's bridge registrations. */
    fun unregister(browser: CefBrowser) {
        scripts.remove(browser.identifier)
        handlers.remove(browser.identifier)
    }

    /**
     * Parses a bridge message: the type, then base64 fields, joined by `|`
     * (see [BRIDGE_QUERY_JS]). Undecodable fields come back as their raw text.
     */
    fun parseBridge(request: String): Pair<String, List<String>> {
        val parts = request.split('|')
        val fields = parts.drop(1).map { field ->
            runCatching { Base64.decode(field).decodeToString() }.getOrDefault(field)
        }
        return parts.first() to fields
    }

    private fun cefCacheDir(): File {
        val cacheHome = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), ".cache").path
        return File(cacheHome, "opencode-mobile/cef").apply { mkdirs() }
    }

    /**
     * A loadable `file:` URL for a bundled Compose Resources page (`resUri` from
     * `Res.getUri`): in a packaged build that is a `jar:…!` URL Chromium cannot load,
     * so the page's folder is extracted from the jar to the CEF cache first (relative
     * assets like xterm.js then resolve beside the HTML). In dev the resources are
     * already plain files and their URL is used as is.
     */
    fun pageUrl(resUri: String): String {
        val path = resourcePath(resUri)
        val url = Thread.currentThread().contextClassLoader?.getResource(path)
            ?: CefRuntime::class.java.classLoader?.getResource(path)
            ?: return resUri
        if (url.protocol != "jar") return url.toString()
        return runCatching {
            // `url.path` of a jar URL is `file:/…/app.jar!/entry`: drop the scheme and the entry.
            val jarFile = File(url.path.substringBefore('!').removePrefix("jar:file:").removePrefix("file:"))
            val prefix = path.substringBeforeLast('/') + "/"
            val targetDir = File(cefCacheDir(), "pages/$prefix").apply { mkdirs() }
            java.util.jar.JarFile(jarFile).use { jar ->
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
                    val target = File(targetDir, entry.name.removePrefix(prefix))
                    target.parentFile?.mkdirs()
                    jar.getInputStream(entry).use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                }
            }
            File(targetDir, path.substringAfterLast('/')).toURI().toString()
        }.getOrDefault(resUri)
    }

    /**
     * Lookup key for [scriptsByUrl]: the URL path without scheme or leading slashes.
     * Our registered URLs come from [File.toURI] (`file:/…`) while Chromium reports
     * `file:///…`, so the raw strings never match.
     */
    private fun urlKey(url: String): String =
        url.replace(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:/+"), "")

    private fun resourcePath(resUri: String): String = when {
        resUri.contains("!/") -> resUri.substringAfter("!/").substringBefore('?')
        resUri.contains("composeResources/") -> "composeResources/" + resUri.substringAfter("composeResources/")
        else -> resUri.trimStart('/').substringBefore('?')
    }

    private val CEF_ARGS = arrayOf("--no-sandbox", "--disable-dev-shm-usage", "--mute-audio")

    /**
     * The page-side half of the bridge: `ocQuery(type, ...fields)` posts one message.
     * Fields travel base64-encoded so quotes and newlines in terminal input or diagram
     * PNGs need no JSON escaping on either side.
     */
    const val BRIDGE_QUERY_JS: String = """
        function ocQuery() {
          try {
            var fields = Array.prototype.slice.call(arguments, 1).map(function (x) {
              return btoa(unescape(encodeURIComponent(String(x))));
            });
            window.cefQuery({
              request: arguments[0] + "|" + fields.join("|"),
              onSuccess: function () {},
              onFailure: function () {}
            });
          } catch (e) {}
        }
    """
}

/** Serves one in-memory HTML page (already bridge-injected) to Chromium. */
private class PageResourceHandler(private val bytes: ByteArray) : CefResourceHandlerAdapter() {

    private var offset = 0

    override fun processRequest(request: CefRequest, callback: CefCallback): Boolean {
        callback.Continue()
        return true
    }

    override fun getResponseHeaders(response: CefResponse, responseLength: IntRef, redirectUrl: StringRef) {
        response.status = 200
        response.mimeType = "text/html"
        response.setHeaderByName("Access-Control-Allow-Origin", "*", true)
        responseLength.set(bytes.size)
    }

    override fun readResponse(dataOut: ByteArray, bytesToRead: Int, bytesRead: IntRef, callback: CefCallback): Boolean {
        if (offset >= bytes.size) return false
        val count = minOf(bytesToRead, bytes.size - offset)
        System.arraycopy(bytes, offset, dataOut, 0, count)
        offset += count
        bytesRead.set(count)
        return true
    }

    override fun cancel() {
        offset = bytes.size
    }
}
