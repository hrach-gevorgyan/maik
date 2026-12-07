package com.maik.app.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.maik.app.R
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.*

/**
 * The message box: one rounded container holding everything you type with — attach,
 * the text, answer length and the send button — so the bottom of the chat is a
 * single calm shape rather than a field, a row of buttons and a toggle stacked up.
 *
 * Nothing in it appears or disappears as you type, so the text never jumps sideways:
 * attach is always there (dimmed when it can't be used), and the action button only
 * changes what it shows.
 */
@Composable
internal fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    busy: Boolean,
    ready: Boolean,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onVoice: (() -> Unit)? = null,
    photo: String? = null,
    onAttach: (() -> Unit)? = null,
    attachEnabled: Boolean = true,
    onAttachUnavailable: () -> Unit = {},
    onRemovePhoto: () -> Unit = {},
    think: Boolean = false,
    onToggleThink: (() -> Unit)? = null,
    shortAnswers: Boolean? = null,
    onToggleLength: () -> Unit = {},
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val messageBox = stringResource(R.string.chat_message_box)
    // Typing is always allowed, so a question can be ready by the time the model is.
    val canSend = (value.isNotBlank() || photo != null) && !busy && ready

    // The chosen photo waits above the box until it is sent or removed.
    androidx.compose.animation.AnimatedVisibility(visible = photo != null) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp), verticalAlignment = Alignment.Top) {
            photo?.let { PhotoThumb(it, size = 72.dp) }
            MaikIconButton(description = stringResource(R.string.photo_remove), onClick = onRemovePhoto) {
                Close(scheme.onSurfaceVariant)
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .heightIn(min = 56.dp)
            // 28 dp corners are a full pill at the resting 56 dp height, and stay a
            // soft rectangle rather than a lozenge once a long message grows it.
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.surfaceVariant)
            .padding(4.dp),
        // Buttons stay on the bottom line while the text grows upwards.
        verticalAlignment = Alignment.Bottom
    ) {
        if (onAttach != null) {
            val attachLabel = stringResource(R.string.photo_add)
            val attachSource = rememberPressSource()
            Box(
                Modifier
                    .size(48.dp)
                    .pressable(attachSource)
                    .clip(Corners.pill)
                    .semantics { contentDescription = attachLabel }
                    // Still tappable when dimmed, to say why: a control that silently
                    // does nothing looks broken.
                    .clickable(attachSource, LocalIndication.current, role = Role.Button, onClick = if (attachEnabled) onAttach else onAttachUnavailable),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.alpha(if (attachEnabled) 1f else 0.38f)) { Plus(scheme.onSurfaceVariant) }
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }

        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // Always the same words. While maik answers, the dots in the chat say so;
            // when the model can't start, the strip at the top says why.
            if (value.isEmpty()) {
                Text(
                    stringResource(R.string.chat_ask_maik_anything),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.muted,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            // The hoisted string is the one truth; this only adds the cursor to it. Text
            // arriving from outside (a starter, or sending clearing the box) puts the
            // cursor at the end, while typing leaves it wherever it already was.
            var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
            LaunchedEffect(value) {
                if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
            }
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    onValueChange(it.text)
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .semantics { contentDescription = messageBox }
            )
        }

        if (onToggleThink != null) ThinkButton(think, onToggleThink)
        if (shortAnswers != null) LengthChip(shortAnswers, onToggleLength)

        ActionButton(
            busy = busy,
            canSend = canSend,
            listening = onVoice != null && !busy && value.isBlank() && photo == null,
            onVoice = onVoice ?: {},
            onSend = onSend,
            onStop = onStop
        )
    }
}

/** A bulb that lights up: think this question through first. Slower, for hard ones. */
@Composable
private fun ThinkButton(on: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val context = androidx.compose.ui.platform.LocalContext.current
    val label = stringResource(R.string.chat_think)
    val hint = stringResource(R.string.chat_think_on)
    val source = rememberPressSource()
    val fill by animateColorAsState(if (on) scheme.primary else Color.Transparent, tween(Motion.NORMAL), label = "think")
    Box(
        Modifier
            .width(40.dp)
            .height(48.dp)
            .pressable(source)
            .semantics { contentDescription = label }
            .toggleable(
                value = on,
                interactionSource = source,
                indication = null,
                role = Role.Switch,
                onValueChange = {
                    buzz()
                    if (it) toast(context, hint)
                    onToggle()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(36.dp).clip(Corners.pill).background(fill), contentAlignment = Alignment.Center) {
            BulbGlyph(if (on) scheme.onPrimary else scheme.muted)
        }
    }
}

/**
 * "Short ▾" or "Long ▾" inside the box: how long the next answer will be, one tap to
 * switch. It used to be a row of its own above the box, the loudest thing on screen
 * for a setting most people change once.
 */
@Composable
private fun LengthChip(short: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val switchLabel = stringResource(R.string.chat_switch_length)
    val source = rememberPressSource()
    // 32 dp to look at, inside the box's 48 dp line so it is as easy to hit as the rest.
    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .pressable(source)
                .height(32.dp)
                .clip(Corners.pill)
                .clickable(source, LocalIndication.current, role = Role.Button, onClickLabel = switchLabel) {
                    buzz()
                    onToggle()
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedContent(
                targetState = short,
                transitionSpec = { fadeIn(tween(Motion.NORMAL)) togetherWith fadeOut(tween(Motion.QUICK)) },
                label = "length"
            ) { isShort ->
                Text(
                    stringResource(if (isShort) R.string.style_short else R.string.style_detailed),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.muted
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
                ChevronVertical(scheme.muted, up = false)
            }
        }
    }
}

/**
 * The button at the end of the box. Empty box: a plain microphone, since there is
 * nothing to send yet. With text: a green circle with the arrow. While answering:
 * the same circle with Stop. Green is kept for these two, so it always means "go"
 * or "halt" and never decoration.
 */
@Composable
private fun ActionButton(
    busy: Boolean,
    canSend: Boolean,
    listening: Boolean,
    onVoice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sendLabel = stringResource(R.string.chat_send)
    val stopLabel = stringResource(R.string.chat_stop)
    val voiceLabel = stringResource(R.string.voice_speak)
    val mode = when {
        busy -> 0
        listening -> 1
        else -> 2
    }
    val lit = busy || canSend
    val fill by animateColorAsState(
        when {
            lit -> scheme.primary
            // Text typed but the model is not ready: the circle is there, but quiet.
            mode == 2 -> scheme.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        tween(Motion.NORMAL),
        label = "sendFill"
    )
    val source = rememberPressSource()
    Box(
        Modifier
            .size(48.dp)
            .pressable(source)
            .semantics {
                contentDescription = when (mode) {
                    0 -> stopLabel
                    1 -> voiceLabel
                    else -> sendLabel
                }
            }
            .clickable(
                enabled = canSend || busy || listening,
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = when (mode) {
                    0 -> onStop
                    1 -> onVoice
                    else -> onSend
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).clip(Corners.pill).background(fill),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = mode,
                // From 0.7, not from nothing: the new glyph grows out of where the old
                // one was instead of popping out of a point.
                transitionSpec = {
                    (fadeIn(tween(Motion.NORMAL)) + scaleIn(tween(Motion.NORMAL), initialScale = 0.7f)) togetherWith
                        (fadeOut(tween(Motion.QUICK)) + scaleOut(tween(Motion.QUICK), targetScale = 0.7f))
                },
                label = "sendGlyph"
            ) { shown ->
                when (shown) {
                    0 -> StopSquare(scheme.onPrimary, side = 14.dp)
                    1 -> Microphone(scheme.onSurfaceVariant)
                    else -> ArrowUp(if (canSend) scheme.onPrimary else scheme.muted)
                }
            }
        }
    }
}
