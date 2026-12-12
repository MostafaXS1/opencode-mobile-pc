package io.github.beppe2880.opencodemobile.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.beppe2880.opencodemobile.core.ui.platform.desktopFormFactor
import io.github.beppe2880.opencodemobile.core.ui.theme.OcRadius
import io.github.beppe2880.opencodemobile.core.ui.theme.OcSpacing
import io.github.beppe2880.opencodemobile.core.ui.theme.OcTheme

/**
 * Modal sheet with token colors. [skipPartiallyExpanded] for forms and long pickers.
 *
 * On desktop there is no bottom edge to anchor to, so the sheet becomes a centered
 * popup dialog instead, like the TUI's modal lists (model picker, new session,
 * filters): same content, centered, dismiss by clicking outside or pressing Esc.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    skipPartiallyExpanded: Boolean = true,
    dismissEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = OcTheme.colors
    if (desktopFormFactor) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                dismissOnClickOutside = dismissEnabled,
                dismissOnBackPress = dismissEnabled,
            ),
        ) {
            Surface(
                shape = RoundedCornerShape(OcRadius.sheet),
                color = c.bgBase,
                contentColor = c.textBase,
                modifier = (if (testTag != null) modifier.testTag(testTag) else modifier)
                    .widthIn(min = 320.dp, max = 560.dp)
                    .heightIn(max = 640.dp)
                    .exposeTestTags(),
            ) {
                // The mobile sheet gets its breathing room from the drag handle area; a
                // centered popup needs the padding inside instead.
                Column(
                    modifier = Modifier.padding(horizontal = OcSpacing.md, vertical = OcSpacing.lg),
                    content = content,
                )
            }
        }
        return
    }
    val canDismiss = rememberUpdatedState(dismissEnabled)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = skipPartiallyExpanded,
            confirmValueChange = { it != SheetValue.Hidden || canDismiss.value },
        ),
        sheetGesturesEnabled = dismissEnabled,
        modifier = (if (testTag != null) modifier.testTag(testTag) else modifier)
            .statusBarsPadding()
            .exposeTestTags(),
        shape = RoundedCornerShape(topStart = OcRadius.sheet, topEnd = OcRadius.sheet),
        containerColor = c.bgBase,
        contentColor = c.textBase,
        scrimColor = c.scrim,
        dragHandle = {
            // Visual-only pill: no focus tooltip or large touch highlight above the sheet.
            Box(
                Modifier
                    .padding(vertical = 22.dp)
                    .size(32.dp, 4.dp)
                    .background(c.layer04, RoundedCornerShape(2.dp)),
            )
        },
        content = content,
    )
}
