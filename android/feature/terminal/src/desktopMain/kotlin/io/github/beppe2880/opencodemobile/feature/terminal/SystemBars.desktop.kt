package io.github.beppe2880.opencodemobile.feature.terminal

import androidx.compose.runtime.Composable

/** A desktop window has no system bars to hide. */
@Composable
internal actual fun SystemBarsHidden(hidden: Boolean) = Unit
