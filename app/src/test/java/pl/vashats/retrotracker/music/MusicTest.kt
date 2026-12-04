package pl.vashats.retrotracker.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.sqrt

class MusicTest {
    private fun renderSeconds(seed: Long, seconds: Double, skip: Double = 0.0): FloatArray {
        val r = SongRenderer(SongGenerator.generate(seed), 22050)
        if (skip > 0) r.seek((skip * 22050).toLong())
        val frames = (seconds * 22050).toInt()
        val out = FloatArray(frames * 2)
        var done = 0
        val buf = FloatArray(1024 * 2)
        while (done < frames) {
            val n = r.render(buf, minOf(1024, frames - done))
            if (n == 0) break
            System.arraycopy(buf, 0, out, done * 2, n * 2)
            done += n
        }
        return out
    }

    private fun rms(a: FloatArray): Double = sqrt(a.sumOf { (it * it).toDouble() } / a.size)

    @Test
    fun sameSeedGivesIdenticalSongAndAudio() {
        val a = SongGenerator.generate(123456789L)
        val b = SongGenerator.generate(123456789L)
        assertEquals(a.info, b.info)
        assertEquals(a.bpm, b.bpm)
        assertEquals(a.noteCount, b.noteCount)
        assertTrue(renderSeconds(123456789L, 8.0, 20.0).contentEquals(renderSeconds(123456789L, 8.0, 20.0)))
    }

    @Test
    fun differentSeedsGiveDifferentSongs() {
        val pcmA = renderSeconds(1L, 4.0, 30.0)
        val pcmB = renderSeconds(2L, 4.0, 30.0)
        assertFalse(pcmA.contentEquals(pcmB))
        val infos = (0L until 50L).map { SongGenerator.generate(it * 7777L).info.title + SongGenerator.generate(it * 7777L).bpm }.toSet()
        assertTrue("titles should vary", infos.size > 40)
    }

    @Test
    fun audioIsNotSilentAndStaysInRange() {
        for (seed in listOf(7L, 42L, 2026L, 0xBEEFL)) {
            val pcm = renderSeconds(seed, 10.0, 25.0)
            val level = rms(pcm)
            assertTrue("seed $seed rms $level too quiet", level > 0.03)
            assertTrue("seed $seed rms $level too loud", level < 0.7)
            assertTrue(pcm.all { !it.isNaN() && abs(it) <= 1.0f })
        }
    }

    @Test
    fun introStartsWithSound() {
        val pcm = renderSeconds(99L, 3.0)
        assertTrue(rms(pcm) > 0.005)
    }

    @Test
    fun manySeedsGenerateSaneSongs() {
        for (i in 0 until 300) {
            val song = SongGenerator.generate(Rng.mix(i.toLong()))
            assertTrue(song.durationSeconds in 60.0..300.0)
            assertTrue(song.activeChannels >= 8)
            for (ch in song.channels) for (n in ch.notes) {
                assertTrue(n.row >= 0 && n.row < song.totalRows)
                assertTrue(n.length >= 1)
                assertTrue(n.pitch in 24..108)
            }
        }
    }

    @Test
    fun serialRoundTrip() {
        for (i in 0 until 200) {
            val seed = Rng.mix(i.toLong()) and Serial.SEED_MASK
            val serial = Serial.encode(seed)
            assertTrue(serial.matches(Regex("[0-9A-Z]{5}-[0-9A-Z]{5}-[0-9A-Z]{5}")))
            assertEquals(seed, Serial.decode(serial))
            assertEquals(seed, Serial.decode(serial.lowercase().replace("-", " ")))
        }
    }

    @Test
    fun serialRejectsTypos() {
        val serial = Serial.encode(987654321L)
        val c = serial[3]
        val typo = serial.substring(0, 3) + (if (c == 'A') 'B' else 'A') + serial.substring(4)
        assertNull(Serial.decode(typo))
        assertNull(Serial.decode("hello"))
    }

    @Test
    fun stationIsDeterministicAndContinuous() {
        val t = 1_780_000_000_000L
        val a = Station.at(t)
        val b = Station.at(t)
        assertEquals(a.seed, b.seed)
        assertEquals(a.offsetSeconds, b.offsetSeconds, 1e-9)
        val later = Station.at(t + 1000)
        if (later.seed == a.seed) assertEquals(a.offsetSeconds + 1.0, later.offsetSeconds, 1e-6)
        assertTrue(a.offsetSeconds >= 0 && a.offsetSeconds < SongGenerator.generate(a.seed).durationSeconds)
        assertNotEquals(Station.after(a).seed, a.seed)
    }

    @Test
    fun wavHeaderMatchesData() {
        val song = SongGenerator.generate(5L)
        val out = ByteArrayOutputStream()
        WavWriter.write(song, out, 8000)
        val bytes = out.toByteArray()
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals("WAVE", String(bytes, 8, 4))
        val dataLen = (bytes[40].toLong() and 0xFF) or ((bytes[41].toLong() and 0xFF) shl 8) or
            ((bytes[42].toLong() and 0xFF) shl 16) or ((bytes[43].toLong() and 0xFF) shl 24)
        assertEquals(bytes.size - 44L, dataLen)
    }
}
