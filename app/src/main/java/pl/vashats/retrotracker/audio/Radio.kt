package pl.vashats.retrotracker.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import pl.vashats.retrotracker.music.Serial
import pl.vashats.retrotracker.music.Song
import pl.vashats.retrotracker.music.SongGenerator
import pl.vashats.retrotracker.music.SongRenderer
import pl.vashats.retrotracker.music.Station
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

/**
 * The playback engine: a single render thread that writes the synth's PCM into a streaming AudioTrack.
 * Two modes: LIVE follows the offline station schedule (same song on every phone at the same time),
 * OWN plays freshly generated songs (or a typed-in serial) and moves on to a new one when a song ends.
 */
object Radio {
    enum class Mode { LIVE, OWN }

    class Track(val song: Song, val mode: Mode)

    interface Listener {
        fun onTrackChanged(track: Track?) {}
        fun onPlayingChanged(playing: Boolean) {}
    }

    const val SAMPLE_RATE = 44100
    private const val BLOCK = 1024

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val lock = Object()

    @Volatile var current: Track? = null
        private set
    @Volatile var playing = false
        private set
    @Volatile var volume = 0.8f
    @Volatile var positionSeconds = 0.0
        private set

    /** Last ~1024 mono samples for the oscilloscope, and per-channel peaks for the VU meters. */
    val scope = FloatArray(1024)
    @Volatile var scopeWrite = 0
        private set
    val levels = FloatArray(16)
    @Volatile var level = 0f
        private set

    private val history = ArrayDeque<Long>()
    private var pendingSeed: Long? = null
    private var pendingMode: Mode? = null
    private var pendingOffset = 0.0
    private var thread: Thread? = null
    /** The paused song, so Play after Stop resumes an own song where it was. */
    private var kept: SongRenderer? = null
    private var keptMode = Mode.OWN
    @Volatile private var running = false

    fun addListener(l: Listener) { listeners += l }
    fun removeListener(l: Listener) { listeners -= l }

    /** Makes sure something is cued so the UI can show it before the first play. */
    fun ensureCued() {
        if (current == null) cueLive(false)
    }

    fun start() {
        synchronized(lock) {
            if (running) return
            ensureCued()
            running = true
            playing = true
            // when (re)starting live, jump to where the station is now
            if (current?.mode == Mode.LIVE) cueLive(false)
            thread = Thread(::loop, "synth").apply { start() }
        }
        post { listeners.forEach { it.onPlayingChanged(true) } }
    }

    fun stop() {
        val t: Thread?
        val was: Boolean
        synchronized(lock) {
            was = playing
            running = false
            playing = false
            t = thread
            thread = null
        }
        if (t != null && t !== Thread.currentThread()) t.join(500)
        level = 0f
        levels.fill(0f)
        if (was) post { listeners.forEach { it.onPlayingChanged(false) } }
    }

    /** A new song nobody has heard: random 60-bit seed. */
    fun next() {
        current?.let { pushHistory(it.song.seed) }
        cue(Random.nextLong() and Serial.SEED_MASK, Mode.OWN, 0.0)
    }

    fun previous(): Boolean {
        val seed = synchronized(history) { history.removeLastOrNull() } ?: return false
        cue(seed, Mode.OWN, 0.0)
        return true
    }

    val hasPrevious: Boolean get() = synchronized(history) { history.isNotEmpty() }

    fun playSerial(seed: Long) {
        current?.let { pushHistory(it.song.seed) }
        cue(seed, Mode.OWN, 0.0)
    }

    fun goLive() {
        if (current?.mode != Mode.LIVE) current?.let { pushHistory(it.song.seed) }
        cueLive(true)
    }

    fun restart() {
        current?.let { cue(it.song.seed, it.mode, 0.0) }
    }

    private fun pushHistory(seed: Long) = synchronized(history) {
        history.addLast(seed)
        while (history.size > 50) history.removeFirst()
    }

    @Suppress("UNUSED_PARAMETER")
    private fun cueLive(fromUser: Boolean) {
        val tune = Station.at(System.currentTimeMillis())
        cue(tune.seed, Mode.LIVE, tune.offsetSeconds)
    }

    private fun cue(seed: Long, mode: Mode, offset: Double) {
        val song = SongGenerator.generate(seed)
        val track = Track(song, mode)
        synchronized(lock) {
            current = track
            positionSeconds = offset
            pendingSeed = seed
            pendingMode = mode
            pendingOffset = offset
        }
        post { listeners.forEach { it.onTrackChanged(track) } }
    }

    private fun post(r: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) r() else main.post(r)
    }

    private fun createTrack(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setBufferSizeInBytes(maxOf(minBuf * 2, BLOCK * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** Render thread: (re)creates the AudioTrack if the audio server goes away, gives up after a few failures. */
    private fun loop() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        var failures = 0
        while (running) {
            val audio = try { createTrack() } catch (e: Exception) { null }
            if (audio == null) {
                if (++failures > 8) break
                try { Thread.sleep(400) } catch (_: InterruptedException) {}
                continue
            }
            val ok = try { pump(audio) } catch (e: Exception) { false } finally {
                try { audio.pause(); audio.flush(); audio.stop() } catch (_: Exception) {}
                audio.release()
            }
            if (!ok && running) {
                if (++failures > 8) break
                try { Thread.sleep(400) } catch (_: InterruptedException) {}
            }
        }
        if (running) {
            // could not get an audio output: report "stopped" instead of crashing
            synchronized(lock) { running = false; playing = false; if (thread === Thread.currentThread()) thread = null }
            level = 0f
            post { listeners.forEach { it.onPlayingChanged(false) } }
        }
    }

    /** Streams blocks until stopped (true) or until the AudioTrack fails (false). */
    private fun pump(audio: AudioTrack): Boolean {
        val fbuf = FloatArray(BLOCK * 2)
        val sbuf = ShortArray(BLOCK * 2)
        audio.play()
        while (running) {
            synchronized(lock) {
                val seed = pendingSeed
                if (seed != null) {
                    val song = current?.song?.takeIf { it.seed == seed } ?: SongGenerator.generate(seed)
                    kept = SongRenderer(song, SAMPLE_RATE).also {
                        if (pendingOffset > 0) it.seek((pendingOffset * SAMPLE_RATE).toLong())
                    }
                    keptMode = pendingMode ?: Mode.OWN
                    pendingSeed = null
                }
            }
            val r = kept
            if (r == null || r.finished) {
                advance(keptMode, r?.song?.seed)
                continue
            }
            val n = r.render(fbuf, BLOCK)
            if (n < BLOCK) fbuf.fill(0f, n * 2)
            val vol = volume
            var peak = 0f
            var w = scopeWrite
            for (i in 0 until BLOCK) {
                val l = fbuf[i * 2] * vol
                val rr = fbuf[i * 2 + 1] * vol
                sbuf[i * 2] = (l * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                sbuf[i * 2 + 1] = (rr * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                val m = (fbuf[i * 2] + fbuf[i * 2 + 1]) * 0.5f
                if ((i and 1) == 0) { scope[w] = m; w = (w + 1) and 1023 }
                val a = kotlin.math.abs(m)
                if (a > peak) peak = a
            }
            scopeWrite = w
            level = peak
            for (c in r.levels.indices) if (c < levels.size) levels[c] = r.levels[c]
            positionSeconds = r.position.toDouble() / SAMPLE_RATE
            val written = audio.write(sbuf, 0, BLOCK * 2)
            if (written < 0) return false
        }
        return true
    }

    /** Song ended: live mode follows the station clock, own mode makes a brand-new song. */
    private fun advance(mode: Mode, finishedSeed: Long?) {
        if (mode == Mode.LIVE) {
            var tune = Station.at(System.currentTimeMillis())
            if (tune.seed == finishedSeed) tune = Station.after(tune)
            cue(tune.seed, Mode.LIVE, tune.offsetSeconds)
        } else {
            finishedSeed?.let { pushHistory(it) }
            cue(Random.nextLong() and Serial.SEED_MASK, Mode.OWN, 0.0)
        }
    }
}
