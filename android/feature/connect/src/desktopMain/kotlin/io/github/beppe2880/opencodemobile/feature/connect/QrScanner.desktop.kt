package io.github.beppe2880.opencodemobile.feature.connect

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

// No camera QR scanning on desktop yet: pairing works by pasting the pairing link or by
// entering the server URL and password manually, which the shared connect screen offers.
internal actual val qrScannerSupported: Boolean = false

@Composable
internal actual fun rememberCameraAccess(): CameraAccess = remember {
    object : CameraAccess {
        override val hasCamera: Boolean = false
        override val granted: Boolean = false
        override val denied: Boolean = false

        override fun request() = Unit

        override fun openSettings() = Unit
    }
}

@Composable
internal actual fun CameraPreview(onResult: (String) -> Unit) {
    Box(Modifier.fillMaxSize())
}
