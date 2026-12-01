package com.maik.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.maik.app.ui.theme.Corners
import com.maik.app.ui.theme.Motion
import com.maik.app.ui.theme.muted
import com.maik.app.ui.theme.pressable
import com.maik.app.ui.theme.rememberPressSource
import com.maik.app.ui.theme.tap
import kotlinx.coroutines.launch

/**
 * Words that act as a button: Copy, Retry, Delete, Show details. One look and one
 * 48 dp target wherever they appear, so nothing small is ever hard to hit.
 *
 * [outlined] draws a pill around the words, for the lone low-key action under a
 * screen ("Back") that would otherwise read as a caption.
 */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.muted,
    outlined: Boolean = false,
    onClickLabel: String? = null
) {
    val buzz = tap()
    val source = rememberPressSource()
    val shape = if (outlined) Corners.pill else Corners.small
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .pressable(source)
            .clip(shape)
            .then(if (outlined) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .clickable(source, LocalIndication.current, role = Role.Button, onClickLabel = onClickLabel) {
                buzz()
                onClick()
            }
            .then(
                if (outlined) Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                else Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
    )
}

/**
 * A filled pill that starts something: a suggested question, "Get an answer".
 * Filled rather than outlined: on the near-black ground an outline all but vanished,
 * leaving words floating with nothing to say they could be tapped.
 */
@Composable
fun Chip(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val source = rememberPressSource()
    // 36 dp to look at, 48 dp to hit: the extra height is layout space around it.
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .pressable(source)
            .height(36.dp)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .clickable(source, LocalIndication.current, role = Role.Button) {
                buzz()
                onClick()
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, maxLines = 1)
    }
}

/**
 * A small icon that acts: the copy, read-aloud and retry under a reply. The glyph
 * sits in a 36 dp circle that lights up while pressed, inside a 48 dp target.
 * [description] is what TalkBack says, since there is no visible word.
 */
@Composable
fun IconAction(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val buzz = tap()
    val source = rememberPressSource()
    val pressed by source.collectIsPressedAsState()
    val fill by animateColorAsState(
        if (pressed) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        tween(Motion.QUICK),
        label = "iconPress"
    )
    Box(
        modifier
            .size(48.dp)
            .pressable(source)
            .semantics { contentDescription = description }
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                buzz()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(36.dp).clip(Corners.pill).background(fill),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

/**
 * A few choices of one kind as one control: a pill track with the current choice lit.
 * TalkBack hears a group of radio buttons. [fillWidth] shares the full width out
 * evenly, for a control that stands on its own line.
 */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val density = LocalDensity.current
    // Where each option sits, measured once laid out, so a single lit pill can slide
    // from one to the next. Two pills crossfading in place read as a flicker.
    val spans = remember { mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val span = spans[index]
    val x = remember { Animatable(0.dp, Dp.VectorConverter) }
    val w = remember { Animatable(0.dp, Dp.VectorConverter) }
    LaunchedEffect(span) {
        val (left, width) = span ?: return@LaunchedEffect
        // The first placement lands where it belongs; only a change of choice slides.
        if (w.value == 0.dp) {
            x.snapTo(left)
            w.snapTo(width)
        } else {
            val slide = tween<Dp>(220, easing = FastOutSlowInEasing)
            launch { x.animateTo(left, slide) }
            w.animateTo(width, slide)
        }
    }

    // A fixed 40 dp track, like Material's segmented buttons. Each option used to force
    // its own 48 dp box inside 4 dp of padding, which blew the track up into a 56 dp
    // blob with a small lit pill floating in it.
    Box(
        modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .height(40.dp)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .padding(3.dp)
    ) {
        if (w.value > 0.dp) {
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(x.value.roundToPx(), 0) }
                    .width(w.value)
                    .fillMaxHeight()
                    .clip(Corners.pill)
                    .background(scheme.primary)
            )
        }
        Row(
            (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .fillMaxHeight()
                .selectableGroup()
        ) {
            options.forEachIndexed { i, (value, label) ->
                val on = value == selected
                val ink by animateColorAsState(
                    if (on) scheme.onPrimary else scheme.muted, tween(Motion.NORMAL), label = "segmentText"
                )
                Box(
                    (if (fillWidth) Modifier.weight(1f) else Modifier)
                        .fillMaxHeight()
                        .onPlaced { placed ->
                            spans[i] = with(density) {
                                placed.positionInParent().x.toDp() to placed.size.width.toDp()
                            }
                        }
                        .clip(Corners.pill)
                        .selectable(selected = on, role = Role.RadioButton) {
                            if (!on) {
                                buzz()
                                onSelect(value)
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
                }
            }
        }
    }
}
