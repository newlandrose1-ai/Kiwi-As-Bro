package nz.kiwivoicepad.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun ConfidenceText(
    text: String,
    uncertainSpans: List<UncertainSpan>,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val annotated = remember(
        text,
        uncertainSpans,
        extendedColors.confidenceHighlight,
    ) {
        buildConfidenceAnnotatedString(
            text = text,
            uncertainSpans = uncertainSpans,
            highlightColor = extendedColors.confidenceHighlight,
        )
    }

    Text(
        text = annotated,
        onTextLayout = { layoutResult = it },
        modifier = modifier.drawBehind {
            val layout = layoutResult ?: return@drawBehind
            drawDottedConfidenceUnderlines(
                textLayoutResult = layout,
                textLength = text.length,
                uncertainSpans = uncertainSpans,
                underlineColor = extendedColors.confidenceUnderline,
            )
        },
        style = style,
        color = color,
    )
}

@Composable
fun rememberConfidenceVisualTransformation(
    uncertainSpans: List<UncertainSpan>,
): VisualTransformation {
    val extendedColors = KiwiVoiceTheme.extendedColors
    return remember(
        uncertainSpans,
        extendedColors.confidenceHighlight,
    ) {
        ConfidenceVisualTransformation(
            uncertainSpans = uncertainSpans,
            highlightColor = extendedColors.confidenceHighlight,
        )
    }
}

fun DrawScope.drawDottedConfidenceUnderlines(
    textLayoutResult: TextLayoutResult,
    textLength: Int,
    uncertainSpans: List<UncertainSpan>,
    underlineColor: Color,
) {
    if (textLength <= 0 || uncertainSpans.isEmpty()) return

    val strokeWidth = 1.6.dp.toPx()
    val dotLength = 1.5.dp.toPx()
    val gapLength = 3.2.dp.toPx()
    val pathEffect = PathEffect.dashPathEffect(floatArrayOf(dotLength, gapLength), 0f)
    val yOffsetBelowBaseline = 3.dp.toPx()

    uncertainSpans.forEach { span ->
        val start = span.start.coerceIn(0, textLength)
        val end = span.endExclusive.coerceIn(start, textLength)
        if (start >= end) return@forEach

        val startLine = textLayoutResult.getLineForOffset(start)
        val endLine = textLayoutResult.getLineForOffset((end - 1).coerceAtLeast(start))

        for (line in startLine..endLine) {
            val lineStart = if (line == startLine) start else textLayoutResult.getLineStart(line)
            val lineEnd = if (line == endLine) end else textLayoutResult.getLineEnd(line, visibleEnd = true)
            if (lineStart >= lineEnd) continue

            val x1 = textLayoutResult.getHorizontalPosition(lineStart, usePrimaryDirection = true)
            val x2 = textLayoutResult.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
            val left = minOf(x1, x2)
            val right = maxOf(x1, x2)
            if (right <= left) continue

            val baseline = textLayoutResult.getLineBaseline(line)
            val bottom = textLayoutResult.getLineBottom(line)
            val y = (baseline + yOffsetBelowBaseline).coerceAtMost(bottom - strokeWidth)

            drawLine(
                color = underlineColor,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
                pathEffect = pathEffect,
            )
        }
    }
}

private fun buildConfidenceAnnotatedString(
    text: String,
    uncertainSpans: List<UncertainSpan>,
    highlightColor: Color,
): AnnotatedString {
    if (uncertainSpans.isEmpty() || text.isEmpty()) {
        return AnnotatedString(text)
    }

    return buildAnnotatedString {
        append(text)
        uncertainSpans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.endExclusive.coerceIn(start, text.length)
            if (start < end) {
                addStyle(
                    style = SpanStyle(background = highlightColor),
                    start = start,
                    end = end,
                )
            }
        }
    }
}

private class ConfidenceVisualTransformation(
    private val uncertainSpans: List<UncertainSpan>,
    private val highlightColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = buildConfidenceAnnotatedString(
            text = text.text,
            uncertainSpans = uncertainSpans,
            highlightColor = highlightColor,
        )
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
