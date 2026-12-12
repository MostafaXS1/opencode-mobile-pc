package io.github.beppe2880.opencodemobile.core.network

/** The JVM's IDN codec turns an internationalized host into punycode, like the platform URL parsers. */
internal actual fun idnToAscii(host: String): String? =
    runCatching { java.net.IDN.toASCII(host) }.getOrNull()?.takeIf { name -> name.all { it.code < 0x80 } }
