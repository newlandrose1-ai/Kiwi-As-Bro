package nz.kiwivoicepad.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

data class WordTarget(
    val word: String,
    val start: Int,
    val endExclusive: Int,
)

@Composable
fun TranscriptField(
    transcript: String,
    uncertainSpans: List<UncertainSpan>,
    confidence: Float?,
    glossaryApplied: Boolean,
    personalDictionaryApplied: Boolean,
    wordCount: Int,
    formattedTimer: String,
    isRecording: Boolean,
    onTranscriptChanged: (String) -> Unit,
    onWordCorrectionRequested: (WordTarget) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val visualTransformation = rememberConfidenceVisualTransformation(uncertainSpans)

    var textFieldValueState by remember { mutableStateOf(TextFieldValue(transcript)) }
    val textFieldValue = if (textFieldValueState.text == transcript) {
        textFieldValueState
    } else {
        TextFieldValue(
            text = transcript,
            selection = TextRange(transcript.length),
        )
    }

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var lastTappedWord by remember { mutableStateOf<WordTarget?>(null) }

    val currentTranscript by rememberUpdatedState(transcript)
    val currentUncertainSpans by rememberUpdatedState(uncertainSpans)
    val currentOnWordRequested by rememberUpdatedState(onWordCorrectionRequested)

    val sortedUncertainSpans = remember(transcript, uncertainSpans) {
        uncertainSpans
            .mapNotNull { span ->
                val safeStart = span.start.coerceIn(0, transcript.length)
                val safeEnd = span.endExclusive.coerceIn(safeStart, transcript.length)
                if (safeStart < safeEnd) UncertainSpan(safeStart, safeEnd) else null
            }
            .sortedBy { it.start }
    }

    val activeUncertainIndex = remember(sortedUncertainSpans, textFieldValue.selection) {
        val selMin = textFieldValue.selection.min
        val selMax = textFieldValue.selection.max
        sortedUncertainSpans.indexOfFirst { span ->
            if (textFieldValue.selection.collapsed) {
                selMin in span.start..span.endExclusive
            } else {
                selMin >= span.start && selMax <= span.endExclusive
            }
        }
    }

    val cursorWordTarget = remember(transcript, textFieldValue.selection) {
        if (transcript.isBlank()) {
            null
        } else if (!textFieldValue.selection.collapsed) {
            extractWordTargetForSelection(
                text = transcript,
                start = textFieldValue.selection.min,
                end = textFieldValue.selection.max,
            )
        } else {
            extractWordTargetAtOffset(transcript, textFieldValue.selection.start)
        }
    }

    val wordCountLabel = when (wordCount) {
        0 -> stringResource(R.string.word_count_zero)
        1 -> stringResource(R.string.word_count_one)
        else -> stringResource(R.string.word_count_other, wordCount)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = extendedColors.transcriptSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 232.dp)
                    .verticalScroll(scrollState),
            ) {
                BasicTextField(
                    value = textFieldValue,
                    onValueChange = { updatedValue ->
                        textFieldValueState = updatedValue
                        if (updatedValue.text != transcript) {
                            lastTappedWord = null
                            onTranscriptChanged(updatedValue.text)
                        }
                    },
                    onTextLayout = { layout ->
                        textLayoutResult = layout
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp)
                        .focusRequester(focusRequester)
                        .drawBehind {
                            val layout = textLayoutResult ?: return@drawBehind
                            drawDottedConfidenceUnderlines(
                                textLayoutResult = layout,
                                textLength = transcript.length,
                                uncertainSpans = sortedUncertainSpans,
                                underlineColor = extendedColors.confidenceUnderline,
                            )
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial,
                                )
                                val downPos = down.position
                                var movedPastSlop = false
                                var released = false

                                val completedWithinTimeout = withTimeoutOrNull(
                                    viewConfiguration.longPressTimeoutMillis,
                                ) {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null) break

                                        if ((change.position - downPos).getDistance() > viewConfiguration.touchSlop) {
                                            movedPastSlop = true
                                            break
                                        }
                                        if (!change.pressed) {
                                            released = true
                                            break
                                        }
                                    }
                                    true
                                }

                                if (movedPastSlop || currentTranscript.isBlank()) {
                                    return@awaitEachGesture
                                }

                                val layout = textLayoutResult ?: return@awaitEachGesture
                                val offset = layout.getOffsetForPosition(downPos)
                                val target = extractWordTargetAtOffset(currentTranscript, offset)
                                    ?: return@awaitEachGesture

                                if (completedWithinTimeout == null && !released) {
                                    lastTappedWord = target
                                    currentOnWordRequested(target)
                                } else if (released) {
                                    val isUncertainWord = currentUncertainSpans.any { span ->
                                        target.start < span.endExclusive && target.endExclusive > span.start
                                    }
                                    val tappedSameWordAgain = lastTappedWord?.start == target.start &&
                                        lastTappedWord?.endExclusive == target.endExclusive
                                    lastTappedWord = target

                                    if (isUncertainWord || tappedSameWordAgain) {
                                        currentOnWordRequested(target)
                                    }
                                }
                            }
                        },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = visualTransformation,
                    decorationBox = { innerTextField ->
                        if (transcript.isEmpty()) {
                            Text(
                                text = stringResource(R.string.transcript_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                        }
                        innerTextField()
                    },
                )
            }

            if (sortedUncertainSpans.isNotEmpty() && !isRecording) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (sortedUncertainSpans.size == 1) {
                            stringResource(R.string.low_confidence_hint_one)
                        } else {
                            stringResource(R.string.low_confidence_hint_other, sortedUncertainSpans.size)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extendedColors.confidenceUnderline,
                    )

                    val reviewButtonLabel = if (activeUncertainIndex >= 0 && sortedUncertainSpans.size > 1) {
                        val nextNumber = ((activeUncertainIndex + 1) % sortedUncertainSpans.size) + 1
                        stringResource(
                            R.string.review_next_uncertain_word,
                            nextNumber,
                            sortedUncertainSpans.size,
                        )
                    } else {
                        stringResource(R.string.review_uncertain_words)
                    }

                    OutlinedButton(
                        onClick = {
                            val targetIndex = if (activeUncertainIndex >= 0) {
                                (activeUncertainIndex + 1) % sortedUncertainSpans.size
                            } else {
                                0
                            }
                            val span = sortedUncertainSpans[targetIndex]
                            val wordTarget = extractWordTargetForSelection(
                                text = transcript,
                                start = span.start,
                                end = span.endExclusive,
                            ) ?: WordTarget(
                                word = transcript.substring(span.start, span.endExclusive),
                                start = span.start,
                                endExclusive = span.endExclusive,
                            )

                            textFieldValueState = TextFieldValue(
                                text = transcript,
                                selection = TextRange(wordTarget.start, wordTarget.endExclusive),
                            )
                            lastTappedWord = wordTarget
                            focusRequester.requestFocus()

                            val layout = textLayoutResult
                            if (layout != null && wordTarget.start < transcript.length) {
                                val targetTop = layout.getBoundingBox(wordTarget.start).top
                                val scrollTarget = (targetTop - 24f).roundToInt().coerceAtLeast(0)
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(scrollTarget)
                                }
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FindInPage,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = reviewButtonLabel,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (glossaryApplied || personalDictionaryApplied || (cursorWordTarget != null && !isRecording)) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (glossaryApplied || personalDictionaryApplied) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = stringResource(
                                        when {
                                            glossaryApplied && personalDictionaryApplied ->
                                                R.string.glossary_and_dictionary_applied
                                            glossaryApplied ->
                                                R.string.glossary_applied_indicator
                                            else ->
                                                R.string.dictionary_applied_indicator
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (cursorWordTarget != null && !isRecording) {
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) {
                                    onWordCorrectionRequested(cursorWordTarget)
                                },
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.fix_word_chip, cursorWordTarget.word),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = wordCountLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (confidence != null) {
                        val pct = (confidence.coerceIn(0f, 1f) * 100f).roundToInt()
                        Text(
                            text = stringResource(R.string.transcription_confidence_percent, pct),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isRecording) {
                        Text(
                            text = stringResource(R.string.recording_limit_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        )
                    }
                    Text(
                        text = formattedTimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRecording) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

private fun extractWordTargetAtOffset(text: String, offset: Int): WordTarget? {
    if (text.isEmpty()) return null
    var idx = offset.coerceIn(0, text.length - 1)
    if (!isWordCharacter(text[idx])) {
        if (idx > 0 && isWordCharacter(text[idx - 1])) {
            idx -= 1
        } else {
            return null
        }
    }

    var start = idx
    while (start > 0 && isWordCharacter(text[start - 1])) {
        start--
    }
    var end = idx + 1
    while (end < text.length && isWordCharacter(text[end])) {
        end++
    }

    while (start < end && (text[start] == '-' || text[start] == '\'' || text[start] == '’')) {
        start++
    }
    while (end > start && (text[end - 1] == '-' || text[end - 1] == '\'' || text[end - 1] == '’')) {
        end--
    }

    if (start >= end) return null
    return WordTarget(
        word = text.substring(start, end),
        start = start,
        endExclusive = end,
    )
}

private fun extractWordTargetForSelection(text: String, start: Int, end: Int): WordTarget? {
    val safeStart = start.coerceIn(0, text.length)
    val safeEnd = end.coerceIn(safeStart, text.length)
    if (safeStart >= safeEnd) return null
    val selected = text.substring(safeStart, safeEnd).trim()
    if (selected.isEmpty() || selected.any { it.isWhitespace() }) {
        return extractWordTargetAtOffset(text, safeStart)
    }
    return WordTarget(word = selected, start = safeStart, endExclusive = safeEnd)
}

private fun isWordCharacter(ch: Char): Boolean {
    return ch.isLetterOrDigit() || ch == '-' || ch == '\'' || ch == '’'
}
