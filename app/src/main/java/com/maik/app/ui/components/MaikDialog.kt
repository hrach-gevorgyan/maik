package com.maik.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Every dialog in maik: the same surface, title and buttons, so a question always
 * looks like the same kind of question.
 *
 * [destructive] paints the confirm button in the error colour. With no [confirmLabel]
 * the dismiss button stands alone, for a dialog that only offers a way out. [text] is
 * the usual one-sentence body; [content] replaces it when a dialog needs more.
 */
@Composable
fun MaikDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String? = null,
    onConfirm: () -> Unit = {},
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    dismissLabel: String? = null,
    onDismissClick: () -> Unit = onDismiss,
    dismissColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    text: String? = null,
    content: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val dismissButton: (@Composable () -> Unit)? = dismissLabel?.let { label ->
        {
            TextButton(onClick = onDismissClick) { Text(label, color = dismissColor) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceVariant,
        title = { DialogTitle(title) },
        text = when {
            content != null -> content
            text != null -> ({
                Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            })
            else -> null
        },
        confirmButton = {
            if (confirmLabel != null) {
                TextButton(enabled = confirmEnabled, onClick = onConfirm) {
                    Text(confirmLabel, color = if (destructive) scheme.error else scheme.primary)
                }
            } else {
                dismissButton?.invoke()
            }
        },
        dismissButton = if (confirmLabel != null) dismissButton else null
    )
}
