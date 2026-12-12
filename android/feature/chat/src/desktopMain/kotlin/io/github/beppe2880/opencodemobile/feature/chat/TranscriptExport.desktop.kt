package io.github.beppe2880.opencodemobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser

/**
 * There is no share sheet on desktop, so both save and share choose the target file with
 * the Swing chooser and write the transcript there. Cancelling the chooser is not an error.
 */
@Composable
internal actual fun rememberTranscriptExport(
    onReady: () -> Unit,
    onSaved: () -> Unit,
    onFailure: () -> Unit,
    onCancelled: () -> Unit,
    onProgress: suspend (Long, Long) -> Unit,
): (TranscriptFile, Boolean) -> Unit {
    val ready = rememberUpdatedState(onReady)
    val saved = rememberUpdatedState(onSaved)
    val failed = rememberUpdatedState(onFailure)
    val cancelled = rememberUpdatedState(onCancelled)
    val progress = rememberUpdatedState(onProgress)
    val scope = rememberCoroutineScope()
    return { transcript, _ ->
        scope.launch {
            try {
                val target = withContext(Dispatchers.Main) {
                    val chooser = JFileChooser().apply {
                        dialogType = JFileChooser.SAVE_DIALOG
                        dialogTitle = "Export transcript"
                        selectedFile = File(transcript.name)
                    }
                    if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
                }
                if (target == null) {
                    cancelled.value()
                    return@launch
                }
                ready.value()
                val bytes = transcript.content.encodeToByteArray()
                withContext(Dispatchers.IO) { target.writeBytes(bytes) }
                progress.value(bytes.size.toLong(), bytes.size.toLong())
                saved.value()
            } catch (error: CancellationException) {
                cancelled.value()
                throw error
            } catch (_: Exception) {
                failed.value()
            }
        }
    }
}
