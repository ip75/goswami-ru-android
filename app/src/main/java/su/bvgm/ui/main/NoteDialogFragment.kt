package su.bvgm.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.R
// NoteDialogFragment creates a note via repo.addNoteAutoNumbered (number+color assigned).
import su.bvgm.ui.theme.BvgmTheme

class NoteDialogFragment : DialogFragment() {

    companion object {
        private const val ARG_MEDIA_ID = "media_id"
        private const val ARG_MEDIA_TITLE = "media_title"
        private const val ARG_POSITION_MS = "position_ms"

        fun newInstance(mediaId: Long, title: String, posMs: Long) = NoteDialogFragment().apply {
            arguments = Bundle().apply {
                putLong(ARG_MEDIA_ID, mediaId)
                putString(ARG_MEDIA_TITLE, title)
                putLong(ARG_POSITION_MS, posMs)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val mediaId = requireArguments().getLong(ARG_MEDIA_ID)
        val mediaTitle = requireArguments().getString(ARG_MEDIA_TITLE, "")
        val posMs = requireArguments().getLong(ARG_POSITION_MS)
        val repo = (requireActivity().application as BvgmApplication).repository

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BvgmTheme {
                    NoteDialogContent(
                        posMs = posMs,
                        onDismiss = { dismiss() },
                        onSave = { text ->
                            lifecycleScope.launch {
                                repo.addNoteAutoNumbered(mediaId, mediaTitle, posMs, text)
                                Toast.makeText(requireContext(), R.string.note_saved, Toast.LENGTH_SHORT).show()
                                dismiss()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun NoteDialogContent(
    posMs: Long,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.add_note_at, formatMs(posMs))) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(text = stringResource(id = R.string.note_hint)) },
                singleLine = false
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(trimmed)
                    }
                }
            ) {
                Text(text = stringResource(id = R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = ms / 1000
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}
