package su.bvgm.ui.search

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import su.bvgm.R

@Composable
fun VoiceSearchControl(
    value: String,
    isVoice: Boolean,
    onValueChange: (String) -> Unit,
    onVoiceResult: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val voice = rememberVoiceRecognizer(onVoiceResult)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voice.start() else voice.onPermissionDenied()
    }

    val status = when {
        voice.paused -> stringResource(R.string.voice_paused) to false
        voice.listening -> stringResource(R.string.voice_listening) to false
        voice.recognizing -> stringResource(R.string.voice_recognizing) to false
        voice.errorRes != null -> stringResource(voice.errorRes!!) to true
        else -> null
    }

    OutlinedTextField(
        value = value,
        onValueChange = {
            voice.clearError()
            onValueChange(it)
        },
        label = { Text(text = stringResource(if (isVoice) R.string.voice_search else R.string.search_title)) },
        placeholder = { Text(text = stringResource(R.string.voice_hint), maxLines = 1) },
        singleLine = true,
        supportingText = status?.let { (text, isErrorText) ->
            {
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (voice.isActive) {
                    if (voice.paused) {
                        IconButton(onClick = { voice.resume() }) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = stringResource(R.string.voice_resume))
                        }
                    } else if (voice.listening || voice.recognizing) {
                        IconButton(onClick = { voice.pause() }) {
                            Icon(painter = painterResource(R.drawable.ic_pause), contentDescription = stringResource(R.string.voice_pause))
                        }
                    }
                    IconButton(onClick = { voice.stop() }) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(R.string.voice_cancel))
                    }
                } else {
                    if (value.isNotEmpty()) {
                        IconButton(onClick = {
                            voice.clearError()
                            onValueChange("")
                        }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.voice_clear)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (voice.hasPermission()) voice.start()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_mic),
                            contentDescription = stringResource(R.string.voice_search),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        modifier = modifier
    )
}
