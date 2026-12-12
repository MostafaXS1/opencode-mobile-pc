package io.github.beppe2880.opencodemobile.feature.files

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

internal actual fun decodeImagePreview(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty()) return null
    val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
    var sample = 1
    while (maxOf(image.width, image.height) / (sample * 2) >= MAX_PREVIEW_SIDE) sample *= 2
    if (sample == 1) return image.toComposeImageBitmap()
    val width = image.width / sample
    val height = image.height / sample
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImageRect(image, Rect.makeWH(width.toFloat(), height.toFloat()))
    return surface.makeImageSnapshot().toComposeImageBitmap()
}
