package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Paste goes through the composer's own paste handling on desktop, as on iOS. */
@Composable
internal actual fun rememberComposerContentReceiver(onRead: (AttachmentReadResult) -> Unit): Modifier = Modifier
