package io.github.beppe2880.opencodemobile.core.data

import java.io.File

/**
 * Where the desktop app keeps its files, following the XDG base directories:
 * preferences and secrets in [configDir], disposable caches in [cacheDir].
 */
internal object DesktopPaths {

    val configDir: File = baseDir("XDG_CONFIG_HOME", ".config")

    val cacheDir: File = baseDir("XDG_CACHE_HOME", ".cache")

    private fun baseDir(envVar: String, fallback: String): File {
        val fromEnv = System.getenv(envVar)?.takeIf { it.isNotBlank() }
        val base = fromEnv?.let { File(it) } ?: File(System.getProperty("user.home"), fallback)
        return File(base, "opencode-mobile").apply { mkdirs() }
    }
}
