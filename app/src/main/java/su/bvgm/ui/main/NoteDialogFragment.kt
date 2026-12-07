package su.bvgm.ui.main

import android.app.Dialog
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.db.TrackNoteEntity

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

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val mediaId = requireArguments().getLong(ARG_MEDIA_ID)
        val mediaTitle = requireArguments().getString(ARG_MEDIA_TITLE, "")
        val posMs = requireArguments().getLong(ARG_POSITION_MS)
        val repo = (requireActivity().application as BvgmApplication).repository

        val input = EditText(requireContext()).apply {
            hint = getString(R.string.note_hint)
            setPadding(48, 32, 48, 16)
        }

        return AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.add_note_at, formatMs(posMs)))
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    lifecycleScope.launch {
                        repo.addNote(TrackNoteEntity(
                            mediaId = mediaId,
                            mediaTitle = mediaTitle,
                            positionMs = posMs,
                            text = text
                        ))
                        Toast.makeText(requireContext(), R.string.note_saved, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
    }

    private fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }
}
