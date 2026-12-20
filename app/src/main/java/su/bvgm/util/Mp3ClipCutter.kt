package su.bvgm.util

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Cuts an MP3 file by an approximate time range, copying whole MPEG audio frames.
 * Boundaries are frame-accurate (not sample-accurate), which is fine for clip sharing.
 */
object Mp3ClipCutter {

    @Throws(IOException::class, IllegalArgumentException::class)
    fun cut(source: File, startMs: Long, endMs: Long, outFile: File) {
        require(source.isFile) { "Source file not found: ${source.path}" }
        BufferedInputStream(FileInputStream(source)).use { input ->
            cut(input, startMs, endMs, outFile)
        }
    }

    @Throws(IOException::class, IllegalArgumentException::class)
    fun cut(source: java.io.InputStream, startMs: Long, endMs: Long, outFile: File) {
        require(startMs >= 0) { "startMs must be >= 0" }
        require(endMs > startMs) { "endMs must be > startMs" }

        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, outFile.name + ".tmp")
        try {
            val copied = BufferedInputStream(source).use { input ->
                BufferedOutputStream(FileOutputStream(tmp)).use { output ->
                    copyRange(input, startMs, endMs, output)
                }
            }
            if (!copied) {
                throw IOException("No MP3 frames found in source")
            }
            if (outFile.exists() && !outFile.delete()) {
                throw IOException("Cannot replace output file: ${outFile.path}")
            }
            if (!tmp.renameTo(outFile)) {
                // fallback for cross-device/locked rename
                tmp.copyTo(outFile, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    /**
     * @return true if at least one frame was written.
     */
    private fun copyRange(
        input: BufferedInputStream,
        startMs: Long,
        endMs: Long,
        output: BufferedOutputStream,
    ): Boolean {
        skipId3v2(input)

        val buf = ByteArray(8192)
        var pos = 0
        var currentMs = 0L
        var wroteAny = false
        var eof = false

        // Sliding buffer: frame header/size may straddle reads.
        var window = ByteArray(0)

        fun fillWindow(): Boolean {
            val read = input.read(buf)
            if (read <= 0) return false
            window = if (window.isEmpty()) buf.copyOf(read) else window + buf.copyOf(read)
            return true
        }

        if (!fillWindow()) return false

        while (true) {
            if (pos + 4 > window.size) {
                // keep tail and read more
                val tail = if (pos < window.size) window.copyOfRange(pos, window.size) else ByteArray(0)
                window = tail
                pos = 0
                if (!fillWindow()) break
            }
            if (pos >= window.size) break

            val b0 = window[pos].toInt() and 0xFF
            val b1 = if (pos + 1 < window.size) window[pos + 1].toInt() and 0xFF else -1
            if (b0 != 0xFF || b1 < 0 || (b1 and 0xE0) != 0xE0) {
                pos++
                continue
            }
            if (pos + 4 > window.size) {
                val tail = window.copyOfRange(pos, window.size)
                window = tail
                pos = 0
                if (!fillWindow()) {
                    pos = window.size
                    break
                }
                continue
            }

            val header = ((window[pos].toInt() and 0xFF) shl 24) or
                ((window[pos + 1].toInt() and 0xFF) shl 16) or
                ((window[pos + 2].toInt() and 0xFF) shl 8) or
                (window[pos + 3].toInt() and 0xFF)
            val frameSize = frameSize(header)
            val frameDurationMs = frameDurationMs(header)
            if (frameSize <= 0 || frameSize > 8192 || frameDurationMs <= 0) {
                pos++
                continue
            }

            // make sure full frame is in window
            while (pos + frameSize > window.size) {
                val tail = window.copyOfRange(pos, window.size)
                window = tail
                pos = 0
                val read = input.read(buf)
                if (read <= 0) {
                    eof = true
                    break
                }
                window = window + buf.copyOf(read)
            }
            if (eof && pos + frameSize > window.size) break

            val frameEndMs = currentMs + frameDurationMs
            val overlaps = frameEndMs > startMs && currentMs < endMs
            if (overlaps) {
                output.write(window, pos, frameSize)
                wroteAny = true
            }
            currentMs = frameEndMs
            pos += frameSize

            if (currentMs >= endMs && wroteAny) break

            // compact window occasionally
            if (pos > 65536) {
                window = window.copyOfRange(pos, window.size)
                pos = 0
            }
        }

        if (!wroteAny) {
            // Rough fallback: copy bytes proportionally by frame sync boundaries is complex
            // without total duration; signal failure so caller can report clearly.
            return false
        }
        output.flush()
        return true
    }

    private fun skipId3v2(input: BufferedInputStream) {
        input.mark(10)
        val header = ByteArray(10)
        val read = readFully(input, header, 10)
        if (read < 10) {
            input.reset()
            return
        }
        val isId3 = header[0].toInt().toChar() == 'I' &&
            header[1].toInt().toChar() == 'D' &&
            header[2].toInt().toChar() == '3'
        if (!isId3) {
            input.reset()
            return
        }
        // size is synchsafe 7-bit integer over 4 bytes
        val size = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        skipFully(input, size.toLong())
    }

    private fun readFully(input: BufferedInputStream, dst: ByteArray, n: Int): Int {
        var total = 0
        while (total < n) {
            val r = input.read(dst, total, n - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun skipFully(input: BufferedInputStream, n: Long) {
        var remaining = n
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
                continue
            }
            if (input.read() == -1) break
            remaining--
        }
    }

    // --- MP3 frame parsing (MPEG1/2/2.5 Layer I/II/III) ---

    internal fun frameSize(header: Int): Int {
        val version = (header ushr 19) and 0x3 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5
        val layer = (header ushr 17) and 0x3   // 1=Layer III, 2=Layer II, 3=Layer I
        val bitrateIndex = (header ushr 12) and 0xF
        val sampleRateIndex = (header ushr 10) and 0x3
        val padding = (header ushr 9) and 0x1
        if (version == 1 || layer == 0 || bitrateIndex == 0 || bitrateIndex == 0xF || sampleRateIndex == 3) {
            return -1
        }
        val bitrate = bitrateKbps(version, layer, bitrateIndex) * 1000
        val sampleRate = sampleRateHz(version, sampleRateIndex)
        if (bitrate <= 0 || sampleRate <= 0) return -1
        return when (layer) {
            3 -> { // Layer I
                (12 * bitrate / sampleRate + padding) * 4
            }
            2, 1 -> { // Layer II, III
                val coef = if (layer == 1) 144 else 144 // 144 for both II/III
                val base = if (version == 3) 144 else 72
                base * bitrate / sampleRate + padding
            }
            else -> -1
        }
    }

    internal fun frameDurationMs(header: Int): Int {
        val version = (header ushr 19) and 0x3
        val layer = (header ushr 17) and 0x3
        val sampleRateIndex = (header ushr 10) and 0x3
        if (version == 1 || layer == 0 || sampleRateIndex == 3) return -1
        val sampleRate = sampleRateHz(version, sampleRateIndex)
        if (sampleRate <= 0) return -1
        val samplesPerFrame = when {
            layer == 3 -> 384 // Layer I
            version == 3 -> 1152 // MPEG1 Layer II/III
            else -> 576 // MPEG2/2.5 Layer II/III
        }
        return (samplesPerFrame * 1000L / sampleRate).toInt().coerceAtLeast(1)
    }

    private fun sampleRateHz(version: Int, index: Int): Int {
        val base = when (index) {
            0 -> 44100
            1 -> 48000
            2 -> 32000
            else -> return -1
        }
        return when (version) {
            3 -> base       // MPEG1
            2 -> base / 2   // MPEG2
            0 -> base / 4   // MPEG2.5
            else -> -1
        }
    }

    private fun bitrateKbps(version: Int, layer: Int, index: Int): Int {
        // Tables: [versionGroup][layerGroup][index]
        // versionGroup: 0=MPEG1, 1=MPEG2/2.5
        // layerGroup: 0=Layer I, 1=Layer II, 2=Layer III
        val v = if (version == 3) 0 else 1
        val l = when (layer) {
            3 -> 0 // I
            2 -> 1 // II
            1 -> 2 // III
            else -> return -1
        }
        val table = BITRATES[v][l]
        if (index !in table.indices) return -1
        return table[index]
    }

    private val BITRATES: Array<Array<IntArray>> = arrayOf(
        // MPEG1
        arrayOf(
            intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, -1), // Layer I
            intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, -1),   // Layer II
            intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, -1),   // Layer III
        ),
        // MPEG2 / MPEG2.5
        arrayOf(
            intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, -1), // Layer I
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, -1),      // Layer II
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, -1),      // Layer III
        ),
    )
}
