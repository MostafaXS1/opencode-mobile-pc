package io.github.beppe2880.opencodemobile.core.network

actual fun logWarning(tag: String, message: String) {
    System.err.println("W/$tag: $message")
}

internal actual fun logDebug(tag: String, message: String) {
    System.err.println("D/$tag: $message")
}
