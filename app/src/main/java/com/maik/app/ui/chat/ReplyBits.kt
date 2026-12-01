package com.maik.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maik.app.ChatViewModel
import com.maik.app.R
import com.maik.app.Stage
import com.maik.app.data.Conversation
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.Corners
import com.maik.app.ui.theme.muted
import kotlinx.coroutines.flow.first

/**
 * Whether the bottom of the chat shows "Get an answer": the last message is a question
 * that was never answered, e.g. because Android closed maik while it was being written.
 */
internal fun hasFooter(vm: ChatViewModel, convo: Conversation): Boolean {
    val last = convo.messages.lastOrNull() ?: return false
    if (vm.busy || vm.askWhenLoaded == convo.id || vm.stage !is Stage.Ready) return false
    return last.fromUser
}

/** The height of the row under the latest reply, kept the same whether it is in use or not. */
internal val ReplyActionsHeight = 48.dp

/**
 * Copy, read aloud and try again under the latest reply, as three quiet icons whose
 * first glyph sits on the text's left edge. A row of words under every answer made
 * the bottom of the chat busy; older replies keep these in their long-press sheet.
 * [canContinue] adds a fourth for a reply that hit the length limit.
 */
@Composable
internal fun ReplyActions(
    reading: Boolean,
    canRetry: Boolean,
    canContinue: Boolean,
    stopped: Boolean,
    onCopy: () -> Unit,
    onRead: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ink = MaterialTheme.colorScheme.muted
    Row(
        modifier.fillMaxWidth().height(ReplyActionsHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Each 20 dp glyph is centred in a 48 dp target, 14 dp in from its edge; the
        // row is drawn that far to the left so the first glyph lines up with the text.
        Row(Modifier.offset(x = (-14).dp)) {
            IconAction(stringResource(R.string.chat_copy), onCopy) { CopyGlyph(ink) }
            IconAction(stringResource(if (reading) R.string.voice_stop_reading else R.string.voice_read_aloud), onRead) {
                if (reading) StopSquare(ink) else SpeakerGlyph(ink)
            }
            if (canRetry) IconAction(stringResource(R.string.chat_retry), onRetry) { RetryGlyph(ink) }
            if (canContinue) IconAction(stringResource(R.string.chat_continue), onContinue) { ContinueGlyph(ink) }
        }
        if (stopped) {
            Spacer(Modifier.weight(1f))
            StoppedNote()
        }
    }
}

/** "Stopped", small and to the right, under a reply you cut short. */
@Composable
internal fun StoppedNote() {
    Text(
        stringResource(R.string.chat_stopped),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.muted
    )
}

/**
 * The wait before the first word. On the Smart model it can be several seconds, and
 * three dots alone looked frozen; a word and a counter say it is working.
 */
@Composable
internal fun Thinking(startingModel: String?) {
    // Restarts when a queued question stops waiting for the model and starts being
    // answered, so the counter measures thinking, not loading.
    val seconds = rememberElapsedSeconds(startingModel == null)
    val label = when {
        startingModel != null -> stringResource(R.string.chat_starting_model, startingModel)
        seconds >= 2 -> stringResource(R.string.chat_thinking_seconds, seconds)
        else -> stringResource(R.string.chat_thinking)
    }
    // One fixed description for screen readers; the ticking counter is for the eyes.
    // A live region here made TalkBack read the time aloud every second.
    val answering = stringResource(R.string.chat_maik_is_answering)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clearAndSetSemantics { contentDescription = answering }
    ) {
        TypingDots()
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.muted)
    }
}

/**
 * Said for a few seconds after answer length is changed under a finished reply: the
 * change applies from the next question, and the reply already there can be redone.
 */
@Composable
internal fun LengthHint(short: Boolean, canRedo: Boolean, onRedo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(if (short) R.string.chat_length_next_short else R.string.chat_length_next_long),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (canRedo) {
            TextAction(stringResource(R.string.chat_length_redo), onRedo, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * The model answering this chat, as a tappable chip: "Smart ▾". It sits where a title
 * would, because which model answers matters more here than the chat's name.
 */
@Composable
internal fun ModelChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            // Half strength while an answer is being written, when it can't be changed.
            .alpha(if (enabled) 1f else 0.5f)
            .height(32.dp)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.chat_change_model), onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
            ChevronVertical(scheme.muted, up = false)
        }
    }
}

/** A notice that can be dismissed, with a visible close button rather than a hidden tap. */
@Composable
internal fun NoticeCard(text: String, dismissLabel: String, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corners.card)
            .background(scheme.surfaceVariant)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp)
        )
        MaikIconButton(description = dismissLabel, onClick = onDismiss) {
            Close(scheme.muted)
        }
    }
}

/** Speed figures under a reply, in debug mode only, on the same edge as the text. */
@Composable
internal fun SpeedLine(stats: String) {
    Text(
        stats,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.muted,
        modifier = Modifier.padding(top = 4.dp)
    )
}

/** Older messages the model can no longer see, said once at the top of the chat. */
@Composable
internal fun ContextNotice(dropped: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(
            pluralStringResource(R.plurals.chat_earlier_messages_dropped, dropped, dropped),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.muted
        )
    }
}

/**
 * The streamed reply as it should appear: flowing in at a steady pace rather than in
 * the bursts the model and the publish throttle deliver it in, which read as robotic.
 *
 * The pace adapts to the backlog — never slower than a comfortable reading speed, and
 * fast enough to catch up within about a third of a second — so the text never lags
 * far behind the model. On the graphics chip, which is writing the reply and drawing
 * the screen at once, it publishes at most twenty times a second instead of thirty, so
 * the extra frames don't show up as stutter.
 *
 * [startAt] lets the saved reply pick up where the live one had got to, so the last
 * words keep flowing instead of appearing all at once when the reply is saved. Once
 * caught up it stops asking for frames until there is more text.
 */
@Composable
internal fun rememberSmoothReveal(target: String, gpu: Boolean, startAt: Int = 0): String {
    val latest by rememberUpdatedState(target)
    var shown by remember { mutableIntStateOf(startAt) }
    val gap = if (gpu) GPU_FRAME_GAP_NANOS else FRAME_GAP_NANOS
    LaunchedEffect(gap) {
        var carry = 0f
        var lastFrame = 0L
        var lastPublish = 0L
        while (true) {
            if (shown == latest.length) {
                snapshotFlow { latest.length }.first { it != shown }
                lastFrame = 0L
            }
            withFrameNanos { now ->
                val seconds = if (lastFrame == 0L) 0f else (now - lastFrame) / 1_000_000_000f
                lastFrame = now
                val backlog = latest.length - shown
                when {
                    // Text replaced by something shorter (a new reply): start from it.
                    backlog < 0 -> shown = latest.length
                    backlog > 0 -> {
                        carry += maxOf(MIN_CHARS_PER_SECOND, backlog / CATCH_UP_SECONDS) * seconds
                        if (now - lastPublish >= gap && carry >= 1f) {
                            val step = carry.toInt()
                            carry -= step
                            shown = minOf(latest.length, shown + step)
                            lastPublish = now
                        }
                    }
                }
            }
        }
    }
    return latest.take(shown.coerceAtMost(latest.length))
}

private const val MIN_CHARS_PER_SECOND = 45f
private const val CATCH_UP_SECONDS = 0.35f
private const val FRAME_GAP_NANOS = 33_000_000L
private const val GPU_FRAME_GAP_NANOS = 50_000_000L
