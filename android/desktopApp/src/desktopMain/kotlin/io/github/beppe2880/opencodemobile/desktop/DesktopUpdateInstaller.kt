package io.github.beppe2880.opencodemobile.desktop

import io.github.beppe2880.opencodemobile.core.domain.AppRelease
import io.github.beppe2880.opencodemobile.core.domain.DownloadedUpdate
import io.github.beppe2880.opencodemobile.core.domain.UpdateDownloadProgress
import io.github.beppe2880.opencodemobile.core.domain.UpdateInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.system.exitProcess

/**
 * In-app updates for the AppImage build: downloads the release's AppImage, checks it against
 * the release's SHA256SUMS, swaps it over the running AppImage file and restarts.
 * deb/rpm installs are updated by the system package manager instead, so this installer is
 * only supported inside an AppImage (the `APPIMAGE` environment variable the runtime sets).
 */
class DesktopUpdateInstaller : UpdateInstaller {

    override val supported: Boolean = appImageFile() != null

    override fun canInstall(): Boolean = appImageFile()?.canWrite() == true

    override fun openInstallSettings() = Unit

    override fun download(release: AppRelease): Flow<UpdateDownloadProgress> = flow {
        val asset = release.apk ?: throw IOException("The release has no AppImage")
        val checksumsUrl = asset.checksumsUrl ?: throw IOException("The release has no checksums")
        if (!asset.url.startsWith(DOWNLOAD_BASE) || !checksumsUrl.startsWith(DOWNLOAD_BASE)) {
            throw IOException("Not an asset of this repository's releases")
        }
        val name = asset.url.substringAfterLast('/')
        val expected = checksumOf(checksums(checksumsUrl), name) ?: throw IOException("No checksum for $name")
        val directory = updateDirectory().apply { mkdirs() }
        val part = File(directory, "$name.part")
        val kept = File(directory, updateFileName(release.version))
        try {
            val connection = open(asset.url)
            val total = asset.size.takeIf { it > 0 } ?: connection.contentLengthLong.coerceAtLeast(0)
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var reported = 0L
            var lastEmit = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val time = System.nanoTime() / 1_000_000
                        if (time - lastEmit >= EMIT_INTERVAL_MS) {
                            lastEmit = time
                            reported = downloaded
                            emit(UpdateDownloadProgress.Progress(downloaded, total))
                        }
                    }
                }
            }
            connection.disconnect()
            if (reported != downloaded) emit(UpdateDownloadProgress.Progress(downloaded, total))
            if (!digest.digest().toHex().equals(expected, ignoreCase = true)) {
                throw IOException("The AppImage does not match its checksum")
            }
            if (!part.renameTo(kept)) throw IOException("Could not keep the downloaded AppImage")
            directory.listFiles()?.forEach { if (it.name != kept.name) it.delete() }
            emit(UpdateDownloadProgress.Done)
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
    }.flowOn(Dispatchers.IO)

    override fun install(version: String) {
        val downloaded = File(updateDirectory(), updateFileName(version))
        if (!downloaded.exists()) return
        val target = appImageFile() ?: return
        // Swap the file on disk (the running one is the mounted squashfs, unaffected),
        // then relaunch the new build and leave.
        val staged = File(target.parentFile, target.name + ".update-tmp")
        downloaded.copyTo(staged, overwrite = true)
        staged.setExecutable(true)
        try {
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        ProcessBuilder(target.absolutePath).inheritIO().start()
        exitProcess(0)
    }

    override fun downloaded(): DownloadedUpdate? {
        val file = updateDirectory().listFiles()
            ?.firstOrNull { versionOfUpdateFile(it.name) != null }
            ?: return null
        val version = versionOfUpdateFile(file.name) ?: return null
        return DownloadedUpdate(version, file.length())
    }

    override fun deleteDownloaded() {
        updateDirectory().listFiles()?.forEach { it.delete() }
    }

    private fun checksums(url: String): String {
        val connection = open(url)
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** The connection of [url], following GitHub's redirect to its download host; HTTPS only. */
    private fun open(url: String): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!current.startsWith("https://")) throw IOException("Only HTTPS downloads")
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                current = location ?: throw IOException("A redirect without a target")
                return@repeat
            }
            if (code in 200..299) return connection
            connection.disconnect()
            throw IOException("The server answered $code")
        }
        throw IOException("Too many redirects")
    }
}

/** The AppImage file this process was launched from, or null outside an AppImage. */
private fun appImageFile(): File? = System.getenv("APPIMAGE")?.takeIf { it.isNotBlank() }?.let(::File)

/** Where downloaded updates are kept: the user's cache directory, like the CEF natives. */
private fun updateDirectory(): File {
    val cache = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
        ?: File(System.getProperty("user.home"), ".cache").path
    return File(cache, "opencode-mobile/updates")
}

/** The SHA-256 listed for [name] in a SHA256SUMS file: `<hex>  <name>` or `<hex> *<name>`. */
private fun checksumOf(sums: String, name: String): String? = sums.lineSequence()
    .map { it.trim() }
    .mapNotNull { SumLine.matchEntire(it) }
    .firstOrNull { it.groupValues[2] == name }
    ?.groupValues
    ?.get(1)

private val SumLine = Regex("([0-9a-fA-F]{64})[ \\t]+\\*?(.+)")

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

/** The name a downloaded update is kept as, inside the update directory. */
private fun updateFileName(version: String): String = "$UPDATE_PREFIX$version.AppImage"

/** The version of the kept update named [name], or null when [name] is not one of them. */
private fun versionOfUpdateFile(name: String): String? = name
    .takeIf { it.startsWith(UPDATE_PREFIX) && it.endsWith(".AppImage") }
    ?.removePrefix(UPDATE_PREFIX)
    ?.removeSuffix(".AppImage")
    ?.takeIf { it.isNotEmpty() }

private const val UPDATE_PREFIX = "update-"
private const val DOWNLOAD_BASE = "https://github.com/MostafaXS1/opencode-mobile-pc/releases/download/"
private const val USER_AGENT = "opencode-mobile"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 60_000
private const val MAX_REDIRECTS = 5
private const val BUFFER_SIZE = 64 * 1024
private const val EMIT_INTERVAL_MS = 100L
