package com.maik.app.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.unit.dp
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Motion, gathered in one place so the app moves consistently.
 *
 * The rule throughout: movement explains where something came from. Nothing
 * animates purely for decoration, and nothing outlasts the user's patience —
 * durations are short enough that a fast tap never waits on an animation.
 */
object Motion {
    const val QUICK = 110
    const val NORMAL = 190

    /** Switching light and dark: slow enough to read as a change of light, not a flash. */
    const val THEME = 420

    /** Moving between screens, Material's shared-axis timing. */
    const val AXIS = 300

    /** The old screen is gone within this much of [AXIS], so the two never muddle together. */
    const val AXIS_OUT = 90

    /** How far a screen travels on the way in or out: a nudge, not a slide across. */
    val AXIS_SLIDE = 30.dp

    /** Material's emphasized easing: a quick start that settles gently. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/**
 * True when the user has turned animations off (Developer options, or the
 * accessibility "Remove animations" switch). Compose already shortens its own
 * animations then; this covers the extras that run on their own clock, such as
 * the text fade and the thinking shimmer, so they are skipped rather than frozen.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Read once per launch: the setting changes rarely and a restart picks it up. */
fun animationsOff(): Boolean = !android.animation.ValueAnimator.areAnimatorsEnabled()

/**
 * Going deeper: the new screen slides in from the right as the old one fades out
 * to the left. The old screen fades fast and the new one waits for it, so for a
 * moment there is only ever one screen to look at. [slidePx] is [Motion.AXIS_SLIDE]
 * in pixels.
 */
fun forward(slidePx: Int): ContentTransform = sharedAxis(slidePx)

/** Coming back: the same movement mirrored. */
fun backward(slidePx: Int): ContentTransform = sharedAxis(-slidePx)

private fun sharedAxis(slidePx: Int): ContentTransform =
    (slideInHorizontally(tween(Motion.AXIS, easing = Motion.Emphasized)) { slidePx } +
        fadeIn(tween(Motion.AXIS - Motion.AXIS_OUT, delayMillis = Motion.AXIS_OUT, easing = LinearOutSlowInEasing))) togetherWith
        (slideOutHorizontally(tween(Motion.AXIS, easing = Motion.Emphasized)) { -slidePx } +
            fadeOut(tween(Motion.AXIS_OUT, easing = FastOutLinearInEasing)))

/**
 * The back gesture's preview, played by the finger rather than the clock. The screen
 * being left shrinks a little and drifts towards the edge being swiped from, while
 * the one underneath comes forward; letting go finishes the same movement. Linear
 * throughout, because the system already eases the gesture's progress.
 */
fun predictiveBack(slidePx: Int, fromLeftEdge: Boolean): ContentTransform {
    val drift = if (fromLeftEdge) slidePx else -slidePx
    return (slideInHorizontally(tween(Motion.AXIS, easing = LinearEasing)) { -drift } +
        fadeIn(tween(Motion.AXIS, easing = LinearEasing)) +
        scaleIn(tween(Motion.AXIS, easing = LinearEasing), initialScale = 0.96f)) togetherWith
        (slideOutHorizontally(tween(Motion.AXIS, easing = LinearEasing)) { drift } +
            scaleOut(tween(Motion.AXIS, easing = LinearEasing), targetScale = 0.9f) +
            // Stays fully visible for the first half of the swipe, so it is clearly the
            // thing being pulled away.
            fadeOut(tween(Motion.AXIS / 2, delayMillis = Motion.AXIS / 2, easing = LinearEasing)))
}

/**
 * Shrinks slightly while held and springs back on release. Applied to every tappable
 * surface, it is the single cheapest thing that makes an interface feel responsive
 * rather than inert. Wide rows pass a gentler [pressedScale]: the same 4% on a
 * full-width row moves its edges far more than on a small button.
 */
fun Modifier.pressable(source: MutableInteractionSource, pressedScale: Float = PRESS_SCALE): Modifier = composed {
    if (LocalReducedMotion.current) return@composed Modifier
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Buttons, chips and icons. */
const val PRESS_SCALE = 0.96f

/** Full-width rows: list items, settings rows, sheet actions. */
const val ROW_PRESS_SCALE = 0.985f

/**
  * A short lift into place. Deliberately restrained: an entrance you notice twice
  * is an entrance that is too slow, and a list that assembles itself piece by piece
  * reads as the app struggling rather than as polish.
  */
@Composable
fun RisesIn(
    key: Any?,
    content: @Composable () -> Unit
) {
    var shown by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(Motion.NORMAL)) +
            slideInVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)) { it / 12 }
    ) { content() }
}

/**
  * Whether the app may buzz. Read by [tap] so a single setting reaches every
  * button without each one having to be handed the view model.
  */
val LocalHaptics = staticCompositionLocalOf { true }

/**
 * A tap buzz, silent when the user has turned haptics off. It drives the vibrator
 * directly: the view-based haptic that Compose uses is muted or barely felt on many
 * phones, Samsung's included.
 */
@Composable
fun tap(): () -> Unit = buzzer(strong = true)

/** A lighter tick, for things that happen rather than things you pressed. */
@Composable
fun tick(): () -> Unit = buzzer(strong = false)

@Composable
private fun buzzer(strong: Boolean): () -> Unit {
    val enabled = LocalHaptics.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val vibrator = remember(context) { vibratorOf(context) }
    return remember(enabled, vibrator, strong) {
        {
            if (enabled && vibrator?.hasVibrator() == true) {
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        vibrator.vibrate(
                            android.os.VibrationEffect.createPredefined(
                                if (strong) android.os.VibrationEffect.EFFECT_CLICK
                                else android.os.VibrationEffect.EFFECT_TICK
                            )
                        )
                    } else {
                        vibrator.vibrate(android.os.VibrationEffect.createOneShot(if (strong) 20L else 10L, 120))
                    }
                }
            }
        }
    }
}

private fun vibratorOf(context: android.content.Context): android.os.Vibrator? =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
    }

/**
 * Arrives once: a message, a card, anything new on screen. It rises a little and
 * settles, which reads as "this just happened" without drawing attention to itself.
 */
@Composable
fun AppearsIn(play: Boolean = true, content: @Composable () -> Unit) {
    val still = !play || LocalReducedMotion.current
    val progress = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        // A touch of overshoot so it lands rather than stops, kept well short of a
        // bounce. About 300 ms to settle.
        progress.animateTo(
            1f,
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
        )
    }
    androidx.compose.foundation.layout.Box(
        Modifier.graphicsLayer {
            val p = progress.value
            // Faded in a little ahead of the movement, so the overshoot never shows
            // through as a flicker of opacity.
            alpha = (p * 1.4f).coerceIn(0f, 1f)
            // Up from the message box, a short way, not a slide across the screen.
            translationY = (1f - p) * 24.dp.toPx()
            scaleX = 0.97f + 0.03f * p
            scaleY = 0.97f + 0.03f * p
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
        }
    ) { content() }
}

/** Convenience for the many places that need their own interaction source. */
@Composable
fun rememberPressSource(): MutableInteractionSource =
    remember { MutableInteractionSource() }
