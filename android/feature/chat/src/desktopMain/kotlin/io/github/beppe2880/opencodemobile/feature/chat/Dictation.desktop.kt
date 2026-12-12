package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * There is no desktop speech recognizer wired up yet, so the microphone stays hidden
 * (the cloud recorder in `core:data` still works where the UI offers it).
 */
@Stable
private class UnavailableDictation : Dictation {
    override val available: Boolean = false
    override val listening: Boolean = false
    override val level: Float = 0f

    override fun start(onText: (String) -> Unit, onFailure: (DictationFailure) -> Unit) {
        onFailure(DictationFailure.Unavailable)
    }

    override fun stop() = Unit

    override fun cancel() = Unit
}

@Composable
internal actual fun rememberDictation(): Dictation = remember { UnavailableDictation() }

@Composable
internal actual fun rememberMicPermission(onResult: (Boolean) -> Unit): MicPermission {
    val currentOnResult by rememberUpdatedState(onResult)
    return remember {
        object : MicPermission {
            override fun granted() = false

            override fun request() {
                currentOnResult(false)
            }
        }
    }
}
