package com.maik.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.maik.app.ModelSwitch
import com.maik.app.R
import com.maik.app.data.ModelSpec
import com.maik.app.data.Models
import com.maik.app.ui.components.EditorField
import com.maik.app.ui.components.MaikDialog
import com.maik.app.ui.components.fileSize
import com.maik.app.ui.theme.Corners
import com.maik.app.ui.theme.muted
import com.maik.app.ui.theme.ROW_PRESS_SCALE
import com.maik.app.ui.theme.pressable
import com.maik.app.ui.theme.rememberPressSource

/**
 * Switches which model answers in this chat. Models that are not downloaded are
 * still offered — picking one takes you to the download screen rather than
 * pretending the option doesn't exist.
 */
@Composable
internal fun ModelPicker(
    current: ModelSpec,
    installed: Set<String>,
    onPick: (ModelSpec) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    MaikDialog(
        title = stringResource(R.string.chat_answer_with),
        onDismiss = onDismiss,
        dismissLabel = stringResource(R.string.chat_close)
    ) {
        Column {
            Models.ALL.forEach { model ->
                val selected = model.id == current.id
                val source = rememberPressSource()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(source, ROW_PRESS_SCALE)
                        .clip(Corners.small)
                        .selectable(selected = selected, interactionSource = source, indication = LocalIndication.current, role = Role.RadioButton) { onPick(model) }
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(if (selected) scheme.primary else Color.Transparent, Corners.pill)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            model.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurface
                        )
                        Text(
                            stringResource(model.blurbRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.muted
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (model.id in installed) stringResource(R.string.common_on_this_phone) else fileSize(model.approxBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (model.id in installed) scheme.onSurfaceVariant else scheme.muted
                    )
                }
            }
        }
    }
}

/** Rewrites one of your messages and asks again from that point. */
@Composable
internal fun EditMessageDialog(initial: String, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    MaikDialog(
        title = stringResource(R.string.chat_edit_your_message),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.chat_send_again),
        onConfirm = { onSend(draft) },
        confirmEnabled = draft.isNotBlank(),
        dismissLabel = stringResource(R.string.chat_cancel)
    ) {
        Column {
            EditorField(draft) { draft = it }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.chat_edit_replaces_later),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.muted
            )
        }
    }
}

/** Shown when a chat was held with a different model from the one loaded. */
@Composable
internal fun ModelSwitchDialog(choice: ModelSwitch, onDismiss: () -> Unit, onChoose: (Boolean) -> Unit) {
    MaikDialog(
        title = stringResource(R.string.chat_this_chat_used, choice.chatModel.label),
        // Tapping outside decides nothing; only the buttons choose a model.
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.chat_switch_to, choice.chatModel.label),
        onConfirm = { onChoose(true) },
        dismissLabel = stringResource(R.string.chat_keep, choice.loaded.label),
        onDismissClick = { onChoose(false) },
        text = stringResource(R.string.chat_switch_takes_seconds)
    )
}
