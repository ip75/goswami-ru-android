package su.bvgm.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerServiceResumptionTest {

    @Test
    fun `empty queue returns no resumption items`() {
        val result = playbackResumptionResult(
            itemCount = 0,
            items = { error("items must not be read when queue is empty") },
            currentIndex = 0,
            currentPosition = 0L,
        )

        assertTrue(result.mediaItems.isEmpty())
        assertEquals(C.INDEX_UNSET, result.startIndex)
        assertEquals(C.TIME_UNSET, result.startPositionMs)
    }

    @Test
    fun `non-empty queue returns current items and position`() {
        val mediaItem = MediaItem.Builder().setMediaId("42").build()

        val result = playbackResumptionResult(
            itemCount = 1,
            items = { listOf(mediaItem) },
            currentIndex = 0,
            currentPosition = 15_000L,
        )

        assertEquals(listOf(mediaItem), result.mediaItems)
        assertEquals(0, result.startIndex)
        assertEquals(15_000L, result.startPositionMs)
    }
}
