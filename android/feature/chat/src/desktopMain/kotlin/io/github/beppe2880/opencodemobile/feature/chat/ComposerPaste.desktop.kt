package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** The "Paste image" action: reads an image flavor from the AWT system clipboard. */
@Composable
internal actual fun rememberPasteImageAction(onRead: (AttachmentReadResult) -> Unit): (() -> Unit)? {
    val scope = rememberCoroutineScope()
    val currentOnRead by rememberUpdatedState(onRead)
    return remember(scope) {
        {
            scope.launch {
                val result = withContext(Dispatchers.IO) { readClipboardImage() }
                currentOnRead(result)
            }
        }
    }
}

/** No recent-copy offer on desktop: the pasteboard is read only when the user pastes. */
@Composable
internal actual fun rememberClipboardImageOffer(onRead: (AttachmentReadResult) -> Unit): ClipboardImageOffer = remember {
    object : ClipboardImageOffer {
        override val available: Boolean = false

        override fun paste() = Unit

        override fun dismiss() = Unit
    }
}

internal actual fun hasClipboardImage(): Boolean = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)
}.getOrDefault(false)

private fun readClipboardImage(): AttachmentReadResult {
    val clipboard = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull()
        ?: return AttachmentReadResult.NoImage
    if (!clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) return AttachmentReadResult.NoImage
    val image = runCatching { clipboard.getData(DataFlavor.imageFlavor) as? BufferedImage }.getOrNull()
        ?: return AttachmentReadResult.NoImage
    val bytes = ByteArrayOutputStream().use { out ->
        ImageIO.write(image, "png", out)
        out.toByteArray()
    }
    val attachment = DesktopAttachments.encode(bytes, "image/png", "pasted_image.png")
        ?: return AttachmentReadResult.NoImage
    return listOf(attachment).toReadResult()
}
