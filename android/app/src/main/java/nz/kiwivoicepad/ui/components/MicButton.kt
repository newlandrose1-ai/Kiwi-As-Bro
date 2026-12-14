package nz.kiwivoicepad.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun MicButton(
    micState: DictationMicState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors

    val micCd = when (micState) {
        DictationMicState.IDLE -> stringResource(R.string.cd_mic_idle)
        DictationMicState.LISTENING -> stringResource(R.string.cd_mic_listening)
        DictationMicState.PROCESSING -> stringResource(R.string.cd_mic_processing)
    }
    val statusText = when (micState) {
        DictationMicState.IDLE -> stringResource(R.string.status_idle)
        DictationMicState.LISTENING -> stringResource(R.string.status_listening)
        DictationMicState.PROCESSING -> stringResource(R.string.status_processing)
    }

    val haloTransition = rememberInfiniteTransition(label = "micHalo")
    val haloScale by haloTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micHaloScale",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(94.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (micState == DictationMicState.LISTENING) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .scale(haloScale)
                        .clip(CircleShape)
                        .background(extendedColors.listeningHalo),
                )
            }

            Surface(
                onClick = onClick,
                enabled = micState != DictationMicState.PROCESSING,
                modifier = Modifier
                    .size(72.dp)
                    .semantics { contentDescription = micCd },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = if (micState == DictationMicState.LISTENING) 8.dp else 4.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (micState) {
                        DictationMicState.IDLE -> {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        DictationMicState.LISTENING -> {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        DictationMicState.PROCESSING -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.75.dp,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = if (micState == DictationMicState.LISTENING) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
fun WaveformIndicator(
    levels: List<Float>,
    micState: DictationMicState,
    modifier: Modifier = Modifier,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    val waveformCd = stringResource(R.string.cd_waveform)

    val activeColor = when (micState) {
        DictationMicState.IDLE -> extendedColors.waveformInactive
        DictationMicState.LISTENING -> MaterialTheme.colorScheme.primary
        DictationMicState.PROCESSING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    }

    Row(
        modifier = modifier
            .height(30.dp)
            .semantics { contentDescription = waveformCd },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        levels.forEachIndexed { index, level ->
            val targetHeight = (level.coerceIn(0.12f, 1f) * 26f).dp
            val animatedHeight by animateDpAsState(
                targetValue = targetHeight,
                animationSpec = tween(durationMillis = 80),
                label = "waveformBar$index",
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(animatedHeight)
                    .clip(CircleShape)
                    .background(activeColor),
            )
        }
    }
}
