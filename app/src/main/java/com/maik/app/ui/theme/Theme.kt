package com.maik.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.maik.app.*
import com.maik.app.R
import com.maik.app.data.*
import com.maik.app.engine.*

/** HK Grotesk, shipped as a single variable font and instanced per weight. */
@OptIn(ExperimentalTextApi::class)
private fun hk(weight: Int) = Font(
    resId = R.font.hk_grotesk,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

val HkGrotesk = FontFamily(hk(300), hk(400), hk(500), hk(600), hk(700), hk(800))

// A deliberately narrow palette: near-black, bone, one acid accent.
private val Ink = Color(0xFF08080B)
private val Surface1 = Color(0xFF121218)
private val Surface2 = Color(0xFF1B1B23)
private val Bone = Color(0xFFEDEDF2)
private val Line = Color(0xFF24242E)

// The same idea inverted: paper, charcoal, and an accent darkened enough to carry
// white text — the acid green is unreadable under black at small sizes.
private val Paper = Color(0xFFF6F6F8)
private val PaperSurface = Color(0xFFFFFFFF)
private val PaperSurfaceAlt = Color(0xFFEDEDF1)
private val Charcoal = Color(0xFF14141A)
private val PaperLine = Color(0xFFC4C4CE)

private val Acid = Color(0xFFD8FF3E)
private val AcidDeep = Color(0xFF4C5F00)

/** Error tint, chosen per scheme so it stays legible on either ground. */
private val DangerDark = Color(0xFFFF9BA6)
private val DangerLight = Color(0xFFB3261E)

internal val Dark = darkColorScheme(
    primary = Acid,
    onPrimary = Ink,
    primaryContainer = Surface2,
    onPrimaryContainer = Acid,
    background = Ink,
    onBackground = Bone,
    surface = Surface1,
    onSurface = Bone,
    surfaceVariant = Surface2,
    onSurfaceVariant = Bone,
    // Sheets and menus sit above the page and must not read as the same plane.
    surfaceContainer = Surface2,
    surfaceContainerHigh = Color(0xFF22222C),
    surfaceContainerHighest = Color(0xFF282833),
    surfaceContainerLow = Surface1,
    surfaceContainerLowest = Ink,
    inverseSurface = Bone,
    inverseOnSurface = Ink,
    outline = Line,
    outlineVariant = Color(0xFF32323E),
    scrim = Color(0xCC000000),
    error = DangerDark,
    onError = Ink,
    errorContainer = Color(0xFF3A1B21),
    onErrorContainer = DangerDark
)

internal val Light = lightColorScheme(
    primary = AcidDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8F5B0),
    onPrimaryContainer = Color(0xFF2B3600),
    background = Paper,
    onBackground = Charcoal,
    surface = PaperSurface,
    onSurface = Charcoal,
    surfaceVariant = PaperSurfaceAlt,
    onSurfaceVariant = Charcoal,
    surfaceContainer = PaperSurfaceAlt,
    surfaceContainerHigh = Color(0xFFE6E6EC),
    surfaceContainerHighest = Color(0xFFDFDFE7),
    surfaceContainerLow = PaperSurface,
    surfaceContainerLowest = Color.White,
    inverseSurface = Charcoal,
    inverseOnSurface = Paper,
    outline = PaperLine,
    outlineVariant = Color(0xFFE7E7EE),
    scrim = Color(0x99000000),
    error = DangerLight,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

internal fun style(size: Int, weight: Int, lineHeight: Int, tracking: Double) = TextStyle(
    fontFamily = HkGrotesk,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp
)

private val MaikType = Typography(
    displayLarge = style(56, 800, 56, -2.0),
    headlineSmall = style(22, 700, 28, -0.6),
    titleMedium = style(16, 600, 22, -0.2),
    bodyLarge = style(16, 400, 24, -0.1),
    bodyMedium = style(15, 400, 22, -0.1),
    // For sentences that are secondary: notices, hints, descriptions. labelSmall's wide
    // tracking suits a two-word ALL-CAPS tag and makes a whole sentence hard to read,
    // most of all for someone reading in a second language.
    bodySmall = style(13, 400, 18, 0.0),
    labelLarge = style(14, 600, 18, 0.0),
    /** Short tags only — "PINNED", "MODEL". Never a sentence; use bodySmall. */
    labelSmall = style(11, 600, 14, 1.2)
)

/**
 * Three corner sizes and no others. The app had grown eight (8 to 24 dp), so nothing
 * quite matched anything else.
 */
object Corners {
    /** Chips, small fields, code blocks. */
    val small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)

    /** Cards, sheets, the composer, message bubbles. */
    val card = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)

    /** Buttons and pills. */
    val pill = androidx.compose.foundation.shape.CircleShape
}

@Composable
fun MaikTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val target = if (dark) Dark else Light

    // The system draws the clock and battery over our background, so it has to be
    // told which way round we are — otherwise light theme gets white-on-white.
    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }

    // Crossfade every colour the app uses, so switching theme reads as one continuous
    // movement. Animating only some of them made sheets and error panels snap mid-fade.
    @Composable
    fun fade(color: Color, label: String) = animateColorAsState(color, tween(Motion.THEME), label = label).value
    val scheme = target.copy(
        primary = fade(target.primary, "primary"),
        onPrimary = fade(target.onPrimary, "onPrimary"),
        primaryContainer = fade(target.primaryContainer, "primaryContainer"),
        onPrimaryContainer = fade(target.onPrimaryContainer, "onPrimaryContainer"),
        background = fade(target.background, "background"),
        onBackground = fade(target.onBackground, "onBackground"),
        surface = fade(target.surface, "surface"),
        onSurface = fade(target.onSurface, "onSurface"),
        surfaceVariant = fade(target.surfaceVariant, "surfaceVariant"),
        onSurfaceVariant = fade(target.onSurfaceVariant, "onSurfaceVariant"),
        surfaceContainer = fade(target.surfaceContainer, "surfaceContainer"),
        surfaceContainerHigh = fade(target.surfaceContainerHigh, "surfaceContainerHigh"),
        surfaceContainerHighest = fade(target.surfaceContainerHighest, "surfaceContainerHighest"),
        surfaceContainerLow = fade(target.surfaceContainerLow, "surfaceContainerLow"),
        surfaceContainerLowest = fade(target.surfaceContainerLowest, "surfaceContainerLowest"),
        inverseSurface = fade(target.inverseSurface, "inverseSurface"),
        inverseOnSurface = fade(target.inverseOnSurface, "inverseOnSurface"),
        outline = fade(target.outline, "outline"),
        outlineVariant = fade(target.outlineVariant, "outlineVariant"),
        error = fade(target.error, "error"),
        onError = fade(target.onError, "onError"),
        errorContainer = fade(target.errorContainer, "errorContainer"),
        onErrorContainer = fade(target.onErrorContainer, "onErrorContainer")
    )

    MaterialTheme(colorScheme = scheme, typography = MaikType, content = content)
}

/**
 * Secondary text: present, but not competing with what it explains.
 *
 * One value in one place. Scattering the same alpha through forty call sites made it
 * drift — three shades of "quiet" appeared where one was meant.
 */
val androidx.compose.material3.ColorScheme.muted: androidx.compose.ui.graphics.Color
    @Composable get() = onSurfaceVariant.copy(alpha = 0.64f)
