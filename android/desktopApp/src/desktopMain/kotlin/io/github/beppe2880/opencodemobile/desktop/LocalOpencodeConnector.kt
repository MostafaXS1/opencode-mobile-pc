package io.github.beppe2880.opencodemobile.desktop

import io.github.beppe2880.opencodemobile.core.domain.CredentialKind
import io.github.beppe2880.opencodemobile.core.domain.ServerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Connects the desktop app to the OpenCode installed on this machine, so launching it on
 * the same computer lands in the session list instead of the pairing screen a phone needs:
 *
 * 1. The background service writes its own address and password to a `service.json`
 *    (`~/.local/state/opencode/service.json`, plus a config copy under
 *    `~/.config/opencode/`). Those are read directly and saved as a password server —
 *    no pairing round-trip, and re-read on every launch, so a restarted service (new
 *    port or password) is picked up instead of leaving a stale profile behind.
 * 2. When nothing answers at those addresses the service is started (`opencode service
 *    start`, polled until reachable) and step 1 retries against the files it just wrote.
 * 3. Failing that, a one-time pairing link (`opencode pair`) is redeemed through the
 *    shared [ServerRepository.pair] flow, like the phone's QR scan.
 *
 * A server the user connected manually (any profile for the local address with another
 * credential) is left alone. Every failure (no `opencode` on this machine, service
 * unreachable) falls through to the manual connect screen. Passwords, pairing codes and
 * tokens are never logged.
 */
internal class LocalOpencodeConnector(private val servers: ServerRepository) {

    suspend fun connectIfNeeded() {
        withContext(Dispatchers.IO) {
            try {
                servers.loaded.first { it }
                // The service is usually already up: connect from its password file.
                if (connectWithServicePassword()) return@withContext
                // It is not (nothing running, or its files are stale): start it, then read
                // the fresh password file it writes.
                val binary = findBinary() ?: return@withContext
                val baseUrl = ensureService(binary) ?: return@withContext
                repeat(WHILE_STARTING_ATTEMPTS) { attempt ->
                    if (connectWithServicePassword()) return@withContext
                    if (attempt < WHILE_STARTING_ATTEMPTS - 1) delay(STATUS_DELAY_MS)
                }
                // A profile saved for this address from an earlier run still works.
                servers.servers.value.firstOrNull { it.baseUrl == baseUrl }?.let {
                    servers.activate(it.id)
                    return@withContext
                }
                connectByPairing(binary, baseUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No local OpenCode (or it refused): the connect screen stays available.
            }
        }
    }

    /** A loopback address plus its service password, from a `service.json` file. */
    private data class LocalService(val baseUrl: String, val password: String)

    /**
     * Tries each `service.json` candidate: an up-to-date saved profile is just activated,
     * otherwise the candidate is validated and saved through [ServerRepository.addWithPassword]
     * (which also refreshes a stale profile for the same address in place).
     */
    private suspend fun connectWithServicePassword(): Boolean {
        // One reachability probe per address: when the service is down its stale files must
        // not short-circuit into activating a dead profile — the caller starts it instead.
        val reachable = mutableMapOf<String, Boolean>()
        for (service in serviceCandidates()) {
            if (!reachable.getOrPut(service.baseUrl) { isReachable(service.baseUrl) }) return false
            val current = servers.servers.value.firstOrNull { it.baseUrl == service.baseUrl }
            if (current != null && current.credential == CredentialKind.Password && current.secret == service.password) {
                servers.activate(current.id)
                pruneStaleLocalProfiles(keepUrl = service.baseUrl)
                return true
            }
            if (servers.addWithPassword(service.baseUrl, service.password, name = LOCAL_NAME).isSuccess) {
                pruneStaleLocalProfiles(keepUrl = service.baseUrl)
                return true
            }
        }
        return false
    }

    /** Removes earlier auto-connected profiles after the service moved to a new address. */
    private suspend fun pruneStaleLocalProfiles(keepUrl: String) {
        servers.servers.value
            .filter { it.name == LOCAL_NAME && it.baseUrl != keepUrl }
            .forEach { servers.remove(it.id) }
    }

    /** The CLI fallback: pair against the background service through `opencode pair`. */
    private suspend fun connectByPairing(binary: String, baseUrl: String) {
        val pairOutput = runCommand(binary, listOf("pair", "--url", baseUrl), OUTPUT_TIMEOUT_SECONDS)
            ?: return
        val (url, code) = extractPairing(pairOutput, baseUrl) ?: return
        if (servers.pair(url, code, name = LOCAL_NAME).isSuccess) {
            pruneStaleLocalProfiles(keepUrl = url)
        }
    }

    /**
     * `(loopback URL, password)` candidates from the service's own files, most authoritative
     * first. The state file carries the running service's URL and password; the config file
     * (written by the Electron app) carries a password for the same service but no port, so
     * it is combined with the state's port when it differs.
     */
    private fun serviceCandidates(): List<LocalService> {
        val state = readServiceFile(stateServiceFile())?.takeIf { it.baseUrl != null && it.password != null }
        val config = readServiceFile(configServiceFile())
        val candidates = mutableListOf<LocalService>()
        if (state != null) {
            candidates += LocalService(state.baseUrl!!, state.password!!)
            val configPassword = config?.password
            if (configPassword != null && configPassword != state.password) {
                candidates += LocalService(state.baseUrl, configPassword)
            }
        }
        return candidates
    }

    private data class ServiceFile(val baseUrl: String?, val password: String?)

    /** Reads one `service.json`; only the URL/port and password fields matter here. */
    private fun readServiceFile(file: File): ServiceFile? {
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        val password = Regex(""""password"\s*:\s*"([^"]*)"""").find(text)?.groupValues?.get(1)
        val url = Regex(""""url"\s*:\s*"([^"]*)"""").find(text)?.groupValues?.get(1)
        return ServiceFile(loopbackUrl(url), password?.takeIf { it.isNotEmpty() })
    }

    /** The service URL as a loopback address (`0.0.0.0` cannot be connected to). */
    private fun loopbackUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val port = Regex("""://[^:/]+:(\d+)""").find(url)?.groupValues?.get(1) ?: return null
        val scheme = url.substringBefore("://", "http")
        return if (scheme == "https") "https://127.0.0.1:$port" else "http://127.0.0.1:$port"
    }

    private fun stateServiceFile(): File =
        File(File(xdgDir("XDG_STATE_HOME", ".local/state"), "opencode"), "service.json")

    private fun configServiceFile(): File =
        File(File(xdgDir("XDG_CONFIG_HOME", ".config"), "opencode"), "service.json")

    private fun xdgDir(envVar: String, fallbackSuffix: String): File {
        val fromEnv = System.getenv(envVar)?.takeIf { it.isNotBlank() }
        return fromEnv?.let { File(it) } ?: File(System.getProperty("user.home"), fallbackSuffix)
    }

    private fun findBinary(): String? {
        val installed = File(System.getProperty("user.home"), ".opencode/bin/opencode")
        return if (installed.isFile && installed.canExecute()) installed.absolutePath else "opencode"
    }

    /**
     * The background service as a reachable loopback URL, starting it first when needed.
     * A status URL alone is not proof of life (a stopped service can leave one behind),
     * so every candidate is probed before it is trusted.
     */
    private suspend fun ensureService(binary: String): String? {
        serviceStatus(binary)?.takeIf { isReachable(it) }?.let { return it }
        runCommand(binary, listOf("service", "start"), OUTPUT_TIMEOUT_SECONDS)
        repeat(STATUS_ATTEMPTS) {
            delay(STATUS_DELAY_MS)
            serviceStatus(binary)?.takeIf { isReachable(it) }?.let { return it }
        }
        return null
    }

    /** Whether anything accepts a TCP connection at the service address (a liveness probe). */
    private fun isReachable(baseUrl: String): Boolean {
        val port = Regex(""":(\d+)$""").find(baseUrl)?.groupValues?.get(1)?.toIntOrNull() ?: return false
        return runCatching {
            java.net.Socket().use { socket ->
                socket.connect(java.net.InetSocketAddress("127.0.0.1", port), REACHABLE_TIMEOUT_MS)
                true
            }
        }.getOrDefault(false)
    }

    private fun serviceStatus(binary: String): String? {
        val output = runCommand(binary, listOf("service", "status"), OUTPUT_TIMEOUT_SECONDS) ?: return null
        val port = Regex("""https?://[^\s:]+:(\d+)""").find(output)?.groupValues?.get(1) ?: return null
        return "http://127.0.0.1:$port"
    }

    /** The loopback pairing link and its one-time code from `opencode pair` output. */
    private fun extractPairing(output: String, baseUrl: String): Pair<String, String>? {
        val links = Regex("""https?://[^\s\]]+/auth/connect/([A-Za-z0-9_\-]+)""")
            .findAll(output)
            .map { it.groupValues[0] to it.groupValues[1] }
            .toList()
        val (url, code) = links.firstOrNull { it.first.startsWith(baseUrl) } ?: links.firstOrNull() ?: return null
        return url.substringBefore("/auth/connect/") to code
    }

    /** A command's full output, or null when it cannot be run or does not finish in time. */
    private fun runCommand(binary: String, args: List<String>, timeoutSeconds: Long): String? {
        val process = try {
            ProcessBuilder(listOf(binary) + args).redirectErrorStream(true).start()
        } catch (_: Exception) {
            return null
        }
        val read = CompletableFuture<ByteArray>()
        thread(name = "opencode-cli") {
            runCatching { process.inputStream.readBytes() }.onSuccess(read::complete).onFailure(read::completeExceptionally)
        }
        val bytes = try {
            read.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: Exception) {
            process.destroyForcibly()
            return null
        }
        if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly()
        return bytes.decodeToString()
    }

    private companion object {
        const val LOCAL_NAME = "This computer"
        const val OUTPUT_TIMEOUT_SECONDS = 20L
        const val STATUS_ATTEMPTS = 15
        const val STATUS_DELAY_MS = 700L
        const val WHILE_STARTING_ATTEMPTS = 3
        const val REACHABLE_TIMEOUT_MS = 600
    }
}
