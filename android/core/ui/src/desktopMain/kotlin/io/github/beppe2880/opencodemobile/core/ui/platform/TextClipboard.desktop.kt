package io.github.beppe2880.opencodemobile.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

/** The AWT system clipboard, guarded so a headless JVM simply reads and writes nothing. */
@Composable
actual fun rememberTextClipboard(): TextClipboard = remember {
    object : TextClipboard {
        override suspend fun getText(): String? = runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
        }.getOrNull()

        override suspend fun setText(text: String) {
            runCatching {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            }
        }
    }
}
