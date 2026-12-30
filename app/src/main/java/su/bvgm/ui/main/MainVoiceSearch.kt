package su.bvgm.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import su.bvgm.R
import su.bvgm.ui.search.VoiceRecognizer

@Composable
fun MainVoiceSearchBar(
    voice: VoiceRecognizer,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onMicClick, enabled = !voice.isActive, role = Role.Button)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (voice.isActive) {
                    val heard = voice.heardText
                    val status = when {
                        voice.submitting && heard.isNotEmpty() -> heard
                        voice.paused -> heard.ifEmpty { stringResource(R.string.voice_paused) }
                        voice.listening -> heard.ifEmpty { stringResource(R.string.voice_listening) }
                        else -> stringResource(R.string.voice_recognizing)
                    }
                    Text(
                        text = when {
                            voice.submitting -> stringResource(R.string.voice_sending)
                            voice.paused -> stringResource(R.string.voice_paused)
                            else -> stringResource(R.string.voice_listening_short)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = status,
                        style = if (heard.length > 48) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (heard.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (voice.listening) {
                        Spacer(modifier = Modifier.height(6.dp))
                        VoiceLevelMeter(
                            level = voice.currentLevel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.main_voice_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.main_voice_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (voice.isActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (voice.paused) {
                        IconButton(onClick = { voice.resume() }) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.voice_resume)
                            )
                        }
                    } else {
                        IconButton(onClick = { voice.pause() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pause),
                                contentDescription = stringResource(R.string.voice_pause)
                            )
                        }
                    }
                    IconButton(onClick = { voice.stop() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.voice_cancel)
                        )
                    }
                }
            } else {
                FilledIconButton(
                    onClick = onMicClick,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_mic),
                        contentDescription = stringResource(R.string.voice_search)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceLevelMeter(level: Float, modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.voice_waveform_desc)
    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val trackH = size.height.coerceAtMost(10.dp.toPx())
        val y = (size.height - trackH) / 2f
        val radius = CornerRadius(trackH / 2f)
        drawRoundRect(
            color = colorScheme.error.copy(alpha = 0.10f),
            topLeft = Offset(0f, y),
            size = Size(size.width, trackH),
            cornerRadius = radius
        )
        val w = (size.width * level.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (w > 0f) {
            drawRoundRect(
                color = colorScheme.error.copy(alpha = 0.25f),
                topLeft = Offset(0f, y),
                size = Size(w, trackH),
                cornerRadius = radius
            )
        }
    }
}
