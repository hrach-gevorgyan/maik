package com.maik.app.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maik.app.R
import com.maik.app.data.formulaAt
import com.maik.app.data.readableFormulas
import com.maik.app.ui.components.TextAction
import com.maik.app.ui.theme.Corners

/**
 * Just enough Markdown for what a small model actually emits: fenced code,
 * inline code, bold, italic, headings, bullet and numbered lists.
 *
 * A full CommonMark parser would be a dependency and a lot of surface area for
 * text that is usually three paragraphs long. Anything unrecognised falls through
 * as plain text, which is the right failure for chat.
 */
sealed interface Block {
    data class Paragraph(val text: String) : Block
    data class Heading(val text: String, val level: Int) : Block
    data class Bullet(val text: String, val ordinal: String?) : Block
    data class Code(val text: String, val language: String?) : Block
}

/**
 * Where a reply can be cut so that everything before the cut is finished and will
 * never parse differently: the last blank line that isn't inside a code fence.
 * Returns 0 when there is no such point yet.
 */
fun stableSplit(source: String): Int {
    var fenceOpen = false
    var lastSafe = 0
    var i = 0
    while (i < source.length) {
        if (source.startsWith("```", i) && (i == 0 || source[i - 1] == '\n')) {
            fenceOpen = !fenceOpen
            i += 3
            continue
        }
        if (!fenceOpen && source.startsWith("\n\n", i)) lastSafe = i + 2
        i++
    }
    return lastSafe
}

fun parseMarkdown(source: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val lines = source.lines()
    val paragraph = StringBuilder()

    fun flush() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) blocks += Block.Paragraph(text)
        paragraph.setLength(0)
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        when {
            trimmed.startsWith("```") -> {
                flush()
                val language = trimmed.removePrefix("```").trim().ifEmpty { null }
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.appendLine(lines[i])
                    i++
                }
                blocks += Block.Code(code.toString().trimEnd('\n'), language)
            }

            HEADING.matches(trimmed) -> {
                flush()
                val (hashes, text) = HEADING.matchEntire(trimmed)!!.destructured
                blocks += Block.Heading(text.trim(), hashes.length.coerceAtMost(3))
            }

            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flush()
                blocks += Block.Bullet(trimmed.drop(2).trim(), null)
            }

            trimmed.matches(ORDERED) -> {
                flush()
                val ordinal = trimmed.takeWhile { it.isDigit() }
                blocks += Block.Bullet(trimmed.dropWhile { it.isDigit() }.drop(2).trim(), ordinal)
            }

            trimmed.isEmpty() -> flush()

            else -> {
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(line.trimEnd())
            }
        }
        i++
    }
    flush()
    return blocks
}

/** "## Title" — a space after the hashes, so "#1 priority" stays a sentence. */
private val HEADING = Regex("^(#{1,6})\\s+(.*)$")

private val ORDERED = Regex("^\\d+[.)] .*")

/**
 * `**bold**`, `*italic*`, `_italic_` and `` `code` `` inside a run of text. Code is
 * set in [codeColor] on a [codeBackground] tint, so it reads as code without borrowing
 * the accent colour.
 */
fun inlineMarkdown(
    source: String,
    codeColor: Color,
    codeBackground: Color = Color.Unspecified
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < source.length) {
        // Before the markers: the "_" in a formula is a subscript, not italics.
        val formula = formulaAt(source, i)
        if (formula != null) {
            append(formula.text)
            i = formula.end
            continue
        }

        // Checked in place: copying the rest of the string at every character made a
        // long paragraph quadratic, redone on every streamed update.
        val bold = source.startsWith("**", i)
        val code = source.startsWith("`", i)
        val italic = !bold && (source.startsWith("*", i) || source.startsWith("_", i))

        val marker = when {
            bold -> "**"
            code -> "`"
            italic -> source[i].toString()
            else -> null
        }

        if (marker == null) {
            append(source[i])
            i++
            continue
        }

        val close = source.indexOf(marker, i + marker.length)
        if (close < 0) {
            // An unmatched marker is far more likely to be punctuation than markup.
            append(source[i])
            i++
            continue
        }

        val inner = source.substring(i + marker.length, close)
        when {
            bold -> withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(readableFormulas(inner)) }
            italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(readableFormulas(inner)) }
            code -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    color = codeColor,
                    background = codeBackground
                )
            ) { append(inner) }
        }
        i = close + marker.length
    }
}

/**
 * Characters [from] until [to] of the source, drawn at [alpha] while they fade in.
 * Only the reply being written has these.
 */
@Immutable
data class FadeSpan(val from: Int, val to: Int, val alpha: Float)

/**
 * [text], the rendered form of the end of [source], with the [fade] spans laid over
 * its last characters. Spans are counted back from the end of the source, which lines
 * up with the end of the rendered block closely enough for a 150 ms fade: the odd
 * Markdown marker can shift it by a character or two.
 */
fun fadeTail(text: AnnotatedString, sourceLength: Int, fade: List<FadeSpan>, color: Color): AnnotatedString {
    if (fade.isEmpty() || text.isEmpty()) return text
    return buildAnnotatedString {
        append(text)
        for (span in fade) {
            val start = (text.length - (sourceLength - span.from)).coerceIn(0, text.length)
            val end = (text.length - (sourceLength - span.to)).coerceIn(0, text.length)
            if (end > start && span.alpha < 1f) {
                addStyle(SpanStyle(color = color.copy(alpha = color.alpha * span.alpha)), start, end)
            }
        }
    }
}

/**
 * [fade] is for the reply being written: the last block only is restyled with it, so
 * the cost per frame is one paragraph however long the reply is. Saved messages pass
 * nothing and are drawn exactly as before.
 */
@Composable
fun MarkdownText(source: String, color: Color, modifier: Modifier = Modifier, fade: List<FadeSpan> = emptyList()) {
    // While a reply streams, only its last paragraph is still changing. Finished
    // paragraphs are parsed once and reused, so a long answer doesn't get re-parsed
    // from the top a dozen times a second.
    val split = stableSplit(source)
    val head = source.substring(0, split)
    val tail = source.substring(split)
    val headBlocks = remember(head) { parseMarkdown(head) }
    val blocks = remember(headBlocks, tail) { headBlocks + parseMarkdown(tail) }
    val scheme = MaterialTheme.colorScheme
    val codeColor = scheme.onSurface
    val codeBackground = scheme.surfaceVariant
    fun styled(text: String) = inlineMarkdown(text, codeColor, codeBackground)
    val body = MaterialTheme.typography.bodyLarge
    // The marker box is one line tall, so the dot or number centres on the first line
    // of its item however many lines the item wraps to.
    val lineHeight = with(LocalDensity.current) { body.lineHeight.toDp() }
    // Only the last block can still be fading in; everything above it is drawn as is.
    fun faded(index: Int, text: AnnotatedString, ink: Color): AnnotatedString =
        if (index == blocks.lastIndex) fadeTail(text, source.length, fade, ink) else text

    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                val previous = blocks[index - 1]
                Spacer(
                    Modifier.height(
                        when {
                            // Room above a heading groups it with what follows, not
                            // with what came before.
                            block is Block.Heading -> 18.dp
                            previous is Block.Heading -> 8.dp
                            block is Block.Bullet && previous is Block.Bullet -> 6.dp
                            else -> 14.dp
                        }
                    )
                )
            }
            when (block) {
                is Block.Paragraph -> Text(
                    faded(index, remember(block.text, codeColor, codeBackground) { styled(block.text) }, color),
                    style = body,
                    color = color
                )

                is Block.Heading -> Text(
                    faded(index, remember(block.text, codeColor, codeBackground) { styled(block.text) }, color),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight(700),
                        fontSize = when (block.level) {
                            1 -> 20.sp
                            2 -> 18.sp
                            else -> 16.sp
                        }
                    ),
                    color = color
                )

                is Block.Bullet -> Row {
                    // One fixed 20 dp marker box for dots and numbers alike, numbers set
                    // flush right, so "9." and "10." line up and every item's text starts
                    // on the same edge. A typed "•" sat at whatever height the font gave it.
                    Box(
                        Modifier.width(20.dp).height(lineHeight),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        val marker = color.copy(alpha = 0.5f)
                        if (block.ordinal == null) {
                            Canvas(Modifier.padding(end = 4.dp).size(5.dp)) { drawCircle(marker) }
                        } else {
                            Text(
                                "${block.ordinal}.",
                                style = body.copy(fontFeatureSettings = "tnum"),
                                color = marker,
                                maxLines = 1,
                                softWrap = false,
                                // A three-digit number may reach left past the box rather
                                // than wrap.
                                modifier = Modifier.wrapContentWidth(Alignment.End, unbounded = true)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        faded(index, remember(block.text, codeColor, codeBackground) { styled(block.text) }, color),
                        style = body,
                        color = color
                    )
                }

                is Block.Code -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(Corners.small)
                        .background(scheme.onSurface.copy(alpha = 0.07f))
                        .padding(PaddingValues(12.dp))
                ) {
                    // Code is the thing people most often want out of a reply whole.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            block.language.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = color.copy(alpha = 0.35f),
                            modifier = Modifier.weight(1f)
                        )
                        val context = LocalContext.current
                        TextAction(
                            stringResource(R.string.chat_copy),
                            onClick = { copyToClipboard(context, block.text) },
                            onClickLabel = stringResource(R.string.chat_copy_code)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    // Code must never force the bubble wider than the screen.
                    Text(
                        faded(index, remember(block.text) { AnnotatedString(block.text) }, color.copy(alpha = 0.9f)),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        ),
                        color = color.copy(alpha = 0.9f),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
            }
        }
    }
}
