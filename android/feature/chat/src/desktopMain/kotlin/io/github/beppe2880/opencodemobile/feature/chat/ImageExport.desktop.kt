package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFileChooser

/**
 * Copy puts the image on the AWT clipboard; Share (there is no share sheet on desktop)
 * saves the files into a folder chosen with the Swing chooser.
 */
@Composable
internal actual fun rememberImageExport(): suspend (List<PreviewImage>, ImageExportMode) -> Unit =
    remember { { images, mode -> exportImages(images, mode) } }

private suspend fun exportImages(images: List<PreviewImage>, mode: ImageExportMode) {
    require(images.isNotEmpty())
    if (mode == ImageExportMode.Copy) {
        val (_, type, bytes) = withContext(Dispatchers.Default) {
            val (fileType, data) = images.single().originalImage()
            Triple(fileType, imageDataFlavor(fileType) ?: error("Unsupported image type"), data)
        }
        withContext(Dispatchers.Main) {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(ImageTransferable(type, bytes), null)
        }
        return
    }
    val directory = withContext(Dispatchers.Main) {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = "Save images"
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    } ?: return
    withContext(Dispatchers.IO) {
        images.forEachIndexed { index, image ->
            val (type, bytes) = image.originalImage()
            File(directory, imageExportName(image.name, index, type)).writeBytes(bytes)
        }
    }
}

private fun imageDataFlavor(type: ImageFileType): DataFlavor? = when (type.mime) {
    "image/png" -> DataFlavor.imageFlavor
    else -> runCatching {
        DataFlavor("image/${type.extension};class=java.io.InputStream")
    }.getOrNull()?.takeIf { it.representationClass == java.io.InputStream::class.java }
}

/** The clipboard image: decoded for the native flavor, original bytes for the MIME flavor. */
private class ImageTransferable(
    private val flavor: DataFlavor,
    private val bytes: ByteArray,
) : Transferable {

    override fun getTransferDataFlavors(): Array<DataFlavor> =
        if (flavor == DataFlavor.imageFlavor) arrayOf(DataFlavor.imageFlavor) else arrayOf(flavor)

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = getTransferDataFlavors().contains(flavor)

    override fun getTransferData(flavor: DataFlavor): Any = when {
        !isDataFlavorSupported(flavor) -> throw UnsupportedFlavorException(flavor)
        flavor == DataFlavor.imageFlavor -> checkNotNull(ImageIO.read(ByteArrayInputStream(bytes)))
        else -> ByteArrayInputStream(bytes)
    }
}
