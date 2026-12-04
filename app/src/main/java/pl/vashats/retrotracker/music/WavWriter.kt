package pl.vashats.retrotracker.music

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** Renders a whole song to a 16-bit stereo PCM .wav file. */
object WavWriter {
    fun write(song: Song, file: File, sampleRate: Int = 44100, progress: (Float) -> Unit = {}) {
        BufferedOutputStream(FileOutputStream(file), 1 shl 16).use { write(song, it, sampleRate, progress) }
    }

    fun write(song: Song, out: OutputStream, sampleRate: Int = 44100, progress: (Float) -> Unit = {}) {
        val renderer = SongRenderer(song, sampleRate)
        val dataBytes = renderer.totalFrames * 4
        out.write(header(dataBytes, sampleRate))
        val block = 4096
        val buf = FloatArray(block * 2)
        val bytes = ByteArray(block * 4)
        while (true) {
            val n = renderer.render(buf, block)
            if (n == 0) break
            for (i in 0 until n * 2) {
                val v = (buf[i] * 32767f).toInt().coerceIn(-32768, 32767)
                bytes[i * 2] = (v and 0xFF).toByte()
                bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            out.write(bytes, 0, n * 4)
            progress(renderer.position.toFloat() / renderer.totalFrames)
        }
    }

    fun header(dataBytes: Long, sampleRate: Int): ByteArray {
        val h = ByteArray(44)
        fun str(at: Int, s: String) { for (i in s.indices) h[at + i] = s[i].code.toByte() }
        fun int(at: Int, v: Long) { for (i in 0 until 4) h[at + i] = ((v shr (8 * i)) and 0xFF).toByte() }
        fun short(at: Int, v: Int) { h[at] = (v and 0xFF).toByte(); h[at + 1] = ((v shr 8) and 0xFF).toByte() }
        str(0, "RIFF"); int(4, 36 + dataBytes); str(8, "WAVE")
        str(12, "fmt "); int(16, 16); short(20, 1); short(22, 2); int(24, sampleRate.toLong())
        int(28, sampleRate * 4L); short(32, 4); short(34, 16)
        str(36, "data"); int(40, dataBytes)
        return h
    }
}
