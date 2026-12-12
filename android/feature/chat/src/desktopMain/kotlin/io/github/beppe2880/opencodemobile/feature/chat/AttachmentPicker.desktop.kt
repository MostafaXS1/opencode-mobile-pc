package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.github.beppe2880.opencodemobile.core.domain.PromptAttachment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.ImageOutputStream
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.io.encoding.Base64
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal actual fun rememberAttachmentPicker(onRead: (AttachmentReadResult) -> Unit): AttachmentPicker {
    val scope = rememberCoroutineScope()
    val currentOnRead by rememberUpdatedState(onRead)
    return remember(scope) {
        object : AttachmentPicker {
            override fun pickPhotos() = pick(scope, imagesOnly = true) { currentOnRead(it) }

            override fun pickFiles() = pick(scope, imagesOnly = false) { currentOnRead(it) }
        }
    }
}

/** The Swing chooser, shown from the UI thread the click arrived on. */
private fun pick(scope: CoroutineScope, imagesOnly: Boolean, onRead: (AttachmentReadResult) -> Unit) {
    val chooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.FILES_ONLY
        isMultiSelectionEnabled = true
        if (imagesOnly) {
            fileFilter = FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "gif", "webp", "bmp")
        }
    }
    if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return
    val files = chooser.selectedFiles.toList().take(AttachmentLimits.MAX_PICKED)
    if (files.isEmpty()) return
    scope.launch {
        val read = withContext(Dispatchers.IO) { files.map { DesktopAttachments.read(it) } }
        onRead(read.toReadResult())
    }
}

/**
 * Turns picked or pasted files into `data:` URI attachments with the same limits as on
 * Android: large photos are downscaled and re-encoded as JPEG, other files are capped.
 */
internal object DesktopAttachments {

    fun read(file: File): PromptAttachment? = runCatching {
        if (!file.isFile || file.length() > AttachmentLimits.MAX_BYTES) return null
        val mime = mimeOf(file)
        encode(file.readBytes(), mime, file.name)
    }.getOrNull()

    fun encode(bytes: ByteArray, mime: String, name: String): PromptAttachment? = runCatching {
        if (bytes.size > AttachmentLimits.MAX_BYTES) return null
        val (outBytes, type, fileName) = if (mime.startsWith("image/") && mime != "image/gif" && needsDownscale(bytes)) {
            val jpeg = downscaleJpeg(bytes) ?: return null
            Triple(jpeg, "image/jpeg", name.substringBeforeLast('.') + ".jpg")
        } else {
            Triple(bytes, mime, name)
        }
        PromptAttachment(
            uri = "data:$type;base64," + Base64.encode(outBytes),
            name = fileName,
            mime = type,
        )
    }.getOrNull()

    private fun mimeOf(file: File): String {
        java.nio.file.Files.probeContentType(file.toPath())?.let { return it }
        return when (file.extension.lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private fun needsDownscale(bytes: ByteArray): Boolean {
        if (bytes.size > AttachmentLimits.KEEP_IMAGE_BYTES) return true
        val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return true
        return max(image.width, image.height) > AttachmentLimits.MAX_IMAGE_SIDE
    }

    private fun downscaleJpeg(bytes: ByteArray): ByteArray? {
        val source = ImageIO.read(bytes.inputStream()) ?: return null
        val side = max(source.width, source.height).toDouble()
        val scale = if (side > AttachmentLimits.MAX_IMAGE_SIDE) AttachmentLimits.MAX_IMAGE_SIDE / side else 1.0
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics: Graphics2D = scaled.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.drawImage(source, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val param = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = AttachmentLimits.JPEG_QUALITY / 100f
        }
        val stream: ImageOutputStream = ImageIO.createImageOutputStream(out)
        try {
            writer.output = stream
            writer.write(null, IIOImage(scaled, null, null), param)
        } finally {
            writer.dispose()
            stream.close()
        }
        return out.toByteArray()
    }
}
