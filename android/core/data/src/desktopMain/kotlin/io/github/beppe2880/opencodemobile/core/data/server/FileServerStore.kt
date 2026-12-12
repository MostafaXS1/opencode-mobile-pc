package io.github.beppe2880.opencodemobile.core.data.server

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.Properties

/**
 * Keeps profiles in a properties file readable only by the owner (`0600` where POSIX
 * permissions exist), like the encrypted stores on Android (Keystore) and iOS (Keychain):
 * the secrets never leave this machine in clear form beyond this file. An unreadable or
 * corrupt file reads as no servers, so the user pairs again instead of the app failing.
 */
internal class FileServerStore(private val file: File) : ServerStore {

    override fun load(): StoredServers {
        val properties = read() ?: return StoredServers()
        return StoredServers(
            profiles = ServerProfilesCodec.decode(properties.getProperty(KEY_PROFILES)),
            activeId = properties.getProperty(KEY_ACTIVE),
        )
    }

    @Synchronized
    override fun save(servers: StoredServers) {
        val properties = Properties()
        properties.setProperty(KEY_PROFILES, ServerProfilesCodec.encode(servers.profiles))
        servers.activeId?.let { properties.setProperty(KEY_ACTIVE, it) }
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { properties.store(it, null) }
        restrictPermissions()
    }

    private fun read(): Properties? = try {
        if (!file.isFile) {
            null
        } else {
            FileInputStream(file).use { Properties().apply { load(it) } }
        }
    } catch (_: Exception) {
        null
    }

    private fun restrictPermissions() {
        runCatching {
            Files.setPosixFilePermissions(
                file.toPath(),
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        }
    }

    private companion object {
        const val KEY_PROFILES = "profiles"
        const val KEY_ACTIVE = "active_id"
    }
}
