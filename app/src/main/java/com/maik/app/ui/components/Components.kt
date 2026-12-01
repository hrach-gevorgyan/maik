package com.maik.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maik.app.R
import com.maik.app.ui.theme.*

/* ================= shared ================= */

@Composable
fun Wordmark(size: Int = 26) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) { append("maik") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(".") }
        },
        fontFamily = HkGrotesk,
        fontWeight = FontWeight(800),
        fontSize = size.sp,
        letterSpacing = (-size * 0.045).sp
    )
}

/**
 * The bar across the top of every screen: back, a title, and a few actions, 56 dp tall.
 *
 * [titleContent], when given, takes the title's place — the chat puts its model chip
 * there. [divider] says whether the hairline under the bar shows; a screen that knows
 * when its content has scrolled under the bar passes that, and the line fades in and
 * out with it instead of sitting there over a page that has not moved.
 */
@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    divider: Boolean = true,
    titleContent: @Composable (() -> Unit)? = null
) {
    val back = stringResource(R.string.common_back)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            val backSource = rememberPressSource()
            Box(
                Modifier
                    .size(48.dp)
                    .pressable(backSource)
                    .clip(Corners.pill)
                    .semantics { contentDescription = back }
                    .clickable(backSource, LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) { ChevronLeft(MaterialTheme.colorScheme.onBackground) }
        } else {
            Spacer(Modifier.width(8.dp))
        }

        if (titleContent != null) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { titleContent() }
        } else {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .semantics { heading() }
            )
        }

        trailing?.invoke()
        Spacer(Modifier.width(8.dp))
    }
    val line by animateFloatAsState(if (divider) 1f else 0f, tween(150), label = "topBarLine")
    Box(Modifier.graphicsLayer { alpha = line }) { HorizontalLine() }
}

@Composable
fun HorizontalLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    )
}

@Composable
fun BigButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val source = rememberPressSource()
    Box(
        Modifier
            .fillMaxWidth()
            .pressable(source)
            .clip(Corners.pill)
            .background(if (enabled) scheme.primary else scheme.surfaceVariant)
            .clickable(enabled = enabled, interactionSource = source, indication = null) {
                buzz()
                onClick()
            }
            .padding(vertical = 17.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) scheme.onPrimary else scheme.muted
        )
    }
}

@Composable
fun MaikIconButton(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = rememberPressSource()
    Box(
        Modifier
            .size(48.dp)
            .pressable(source)
            .clip(Corners.pill)
            .semantics { contentDescription = description }
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun DialogTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface
    )
}

/** The box every text field in maik sits in: one radius, one border, one padding. */
@Composable
private fun FieldFrame(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(Corners.small)
            .background(scheme.background)
            .border(1.dp, scheme.outline, Corners.small)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        content()
    }
}

@Composable
fun EditorField(
    value: String,
    label: String? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    onValueChange: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    FieldFrame {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            maxLines = 10,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = keyboardOptions,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { if (label != null) contentDescription = label }
        )
    }
}

/**
 * The same field, for the one place that needs the cursor position as well: renaming
 * opens with the whole title selected, which a plain String cannot express.
 */
@Composable
fun EditorField(
    value: androidx.compose.ui.text.input.TextFieldValue,
    modifier: Modifier = Modifier,
    label: String? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    FieldFrame {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = modifier
                .fillMaxWidth()
                .semantics { if (label != null) contentDescription = label }
        )
    }
}
