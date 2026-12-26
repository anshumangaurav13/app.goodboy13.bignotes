package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion

/**
 * Explicit state model for inline text field renaming.
 */
sealed class RenameFieldState {
    object Editing : RenameFieldState()
    object Finalized : RenameFieldState()
}

/**
 * Recessed tonal well inline rename editor with tonal halo focus ring.
 * Governed by [RenameFieldState] to prevent duplicate commits.
 */
@Composable
fun InPlaceRenameField(
    initialText: String,
    onCommit: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var editState by remember { mutableStateOf<RenameFieldState>(RenameFieldState.Editing) }
    var textFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = initialText,
                selection = TextRange(0, initialText.length)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val tryCommit: () -> Unit = {
        if (editState is RenameFieldState.Editing) {
            editState = RenameFieldState.Finalized
            val trimmed = textFieldValue.text.trim()
            if (trimmed.isNotEmpty()) onCommit(trimmed) else onCancel()
        }
    }

    val tryCancel: () -> Unit = {
        if (editState is RenameFieldState.Editing) {
            editState = RenameFieldState.Finalized
            onCancel()
        }
    }

    val bgColor by animateColorAsState(
        targetValue = palette.surface0,
        animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion),
        label = "renameBg"
    )

    Row(
        modifier = modifier
            .drawBehind {
                val spread = 2.dp.toPx()
                drawRoundRect(
                    color = palette.accentHalo,
                    topLeft = Offset(-spread, -spread),
                    size = Size(size.width + spread * 2f, size.height + spread * 2f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
            .clip(AcTokens.ShapeInner)
            .background(bgColor)
            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = textFieldValue,
            onValueChange = { if (editState is RenameFieldState.Editing) textFieldValue = it },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        tryCancel()
                        true
                    } else false
                },
            singleLine = true,
            textStyle = textStyle.copy(color = palette.ink),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { tryCommit() })
        )

        AcIconButton(
            icon = Icons.Default.Check,
            contentDescription = "Confirm",
            onClick = tryCommit,
            size = 26.dp,
            iconSize = 15.dp,
            tint = palette.accent
        )

        AcIconButton(
            icon = Icons.Default.Close,
            contentDescription = "Cancel",
            onClick = tryCancel,
            size = 26.dp,
            iconSize = 15.dp,
            tint = palette.inkSubtle
        )
    }
}
