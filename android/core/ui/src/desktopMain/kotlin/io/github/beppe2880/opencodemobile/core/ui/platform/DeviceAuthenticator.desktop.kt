package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// There is no desktop biometric prompt wired up yet, so the app lock stays unavailable
// (hidden) instead of pretending to authenticate, like iOS without a passcode.
@Composable
actual fun rememberDeviceAuthenticator(): DeviceAuthenticator = remember {
    object : DeviceAuthenticator {
        override fun isAvailable(): Boolean = false

        override suspend fun authenticate(title: String, subtitle: String): DeviceAuthResult = DeviceAuthResult.Unavailable
    }
}
