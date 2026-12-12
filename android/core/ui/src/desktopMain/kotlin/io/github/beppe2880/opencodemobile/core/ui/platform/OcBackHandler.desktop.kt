package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable

/** A desktop window has no system back action; navigation goes through the on-screen controls. */
@Composable
actual fun OcBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
