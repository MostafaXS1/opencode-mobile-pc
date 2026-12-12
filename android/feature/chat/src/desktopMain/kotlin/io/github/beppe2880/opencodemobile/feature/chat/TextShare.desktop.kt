package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** There is no share sheet on desktop: sharing text copies it to the clipboard. */
@Composable
internal actual fun rememberTextShare(): (String) -> Unit = remember {
    { text: String ->
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }
    }
}
