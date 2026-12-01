package com.maik.app.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.maik.app.R
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.muted

/** Search within the open chat: the query, where you are among the matches, and up/down. */
@Composable
internal fun FindBar(
    query: String,
    onQuery: (String) -> Unit,
    count: Int,
    position: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.find_in_chat)
    LaunchedEffect(Unit) { focusAfterFirstFrame(focus) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MaikIconButton(description = stringResource(R.string.find_close), onClick = onClose) {
            ChevronLeft(scheme.onBackground)
        }
        Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (query.isEmpty()) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.muted)
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = label }
            )
        }
        if (query.isNotBlank()) {
            Text(
                if (count == 0) stringResource(R.string.find_no_matches)
                else stringResource(R.string.find_position, position + 1, count),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.muted,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            MaikIconButton(description = stringResource(R.string.find_previous), onClick = onPrevious) {
                ChevronVertical(if (count > 1) scheme.onBackground else scheme.onBackground.copy(alpha = 0.38f), up = true)
            }
            MaikIconButton(description = stringResource(R.string.find_next), onClick = onNext) {
                ChevronVertical(if (count > 1) scheme.onBackground else scheme.onBackground.copy(alpha = 0.38f), up = false)
            }
        }
    }
    HorizontalLine()
}
