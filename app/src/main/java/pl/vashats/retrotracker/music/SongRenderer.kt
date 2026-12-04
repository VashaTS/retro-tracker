package pl.vashats.retrotracker.music

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * A small tracker-style software synth: one monophonic voice per channel, notes triggered on row
 * boundaries, arpeggio/vibrato/slide/PWM updated at control rate, band-limited (polyBLEP) pulse and
 * saw, a stepped chip triangle, LFSR-ish noise drums, a ping-pong echo send and a soft clipper.
 * Rendering is deterministic: the same [Song] always yields the same samples.
 */
class SongRenderer(val song: Song, val sampleRate: Int = 44100) {
    private val framesPerRow = sampleRate * song.secondsPerRow
    private val framesPerTick = framesPerRow / song.ticksPerRow
    private val songFrames = ceil(song.totalRows * framesPerRow).toLong()
    /** Song length plus a short tail so the last release and echoes ring out. */
    val totalFrames: Long = songFrames + sampleRate * 3 / 2

    private val channelCount = song.channels.size
    private val starts: Array<LongArray> = Array(channelCount) { c ->
        LongArray(song.channels[c].notes.size) { i -> (song.channels[c].notes[i].row * framesPerRow).roundToLong() }
    }
    private val nextIndex = IntArray(channelCount)
    private val voices = Array(channelCount) { Voice(sampleRate, 0x1234567 + it * 7919) }
    private val gainL = DoubleArray(song.instruments.size)
    private val gainR = DoubleArray(song.instruments.size)

    private val delayFrames = (framesPerRow * 3).toInt().coerceAtLeast(1)
    private val delayL = DoubleArray(delayFrames)
    private val delayR = DoubleArray(delayFrames)
    private var delayPos = 0

    var position: Long = 0
        private set

    /** Peak level per channel of the last rendered block (0..1), for VU meters. */
    val levels = FloatArray(channelCount)

    init {
        for ((i, inst) in song.instruments.withIndex()) {
            val angle = (inst.pan.coerceIn(-1.0, 1.0) + 1) * PI / 4
            gainL[i] = cos(angle) * 1.41421356
            gainR[i] = sin(angle) * 1.41421356
        }
    }

    val finished: Boolean get() = position >= totalFrames

    /** Jumps to [frame]: notes that start from there on are played, delay is cleared. */
    fun seek(frame: Long) {
        position = frame.coerceIn(0, totalFrames)
        for (c in 0 until channelCount) {
            val s = starts[c]
            var i = 0
            while (i < s.size && s[i] < position) i++
            nextIndex[c] = i
            voices[c].reset()
        }
        delayL.fill(0.0); delayR.fill(0.0)
    }

    /**
     * Renders up to [frames] stereo frames into [out] (interleaved L/R floats in -1..1).
     * Returns the number of frames written; less than requested only at the end of the song.
     */
    fun render(out: FloatArray, frames: Int): Int {
        val n = minOf(frames.toLong(), totalFrames - position).toInt().coerceAtLeast(0)
        levels.fill(0f)
        val fadeStartFrame = if (song.fadeStartRow in 0 until song.totalRows) (song.fadeStartRow * framesPerRow).toLong() else -1L
        for (i in 0 until n) {
            val frame = position
            var l = 0.0
            var r = 0.0
            var send = 0.0
            for (c in 0 until channelCount) {
                val notes = song.channels[c].notes
                val st = starts[c]
                var idx = nextIndex[c]
                while (idx < st.size && st[idx] <= frame) {
                    val note = notes[idx]
                    val instIndex = if (note.instrument >= 0) note.instrument else song.channels[c].instrument
                    voices[c].trigger(note, song.instruments[instIndex], instIndex, (note.length * framesPerRow).toLong(), framesPerTick)
                    idx++
                }
                nextIndex[c] = idx
                val v = voices[c]
                if (!v.active) continue
                val s = v.next()
                val a = abs(s).toFloat()
                if (a > levels[c]) levels[c] = a
                l += s * gainL[v.instIndex]
                r += s * gainR[v.instIndex]
                send += s * v.send
            }
            // ping-pong echo, 3 rows (a dotted eighth) long
            val dl = delayL[delayPos]
            val dr = delayR[delayPos]
            delayL[delayPos] = send + dr * 0.38
            delayR[delayPos] = dl * 0.38
            delayPos++
            if (delayPos == delayFrames) delayPos = 0
            l += dl * 0.45
            r += dr * 0.45

            var gain = 0.9
            if (fadeStartFrame >= 0 && frame > fadeStartFrame) {
                gain *= (1.0 - (frame - fadeStartFrame).toDouble() / (songFrames - fadeStartFrame)).coerceIn(0.0, 1.0)
            }
            out[i * 2] = softClip(l * gain).toFloat()
            out[i * 2 + 1] = softClip(r * gain).toFloat()
            position++
        }
        return n
    }

    private fun softClip(x: Double): Double {
        val c = x.coerceIn(-3.0, 3.0)
        return c * (27 + c * c) / (27 + 9 * c * c)
    }
}

internal class Voice(private val sampleRate: Int, noiseSeed: Int) {
    var active = false
        private set
    var instIndex = 0
        private set
    var send = 0.0
        private set
    private var inst: Instrument? = null
    private var t = 0L
    private var gate = 0L
    private var pitch = 0.0
    private var slideFrom = 0.0
    private var slideFrames = 0L
    private var arp: IntArray? = null
    private var framesPerTick = 1.0
    private var velocity = 1.0
    private var phase = 0.0
    private var inc = 0.0
    private var duty = 0.5
    private var lowpass = 0.0
    private var noiseLow = 0.0
    private var noise = noiseSeed
    private var releaseLevel = 0.0
    private var level = 0.0
    private var attackF = 1.0
    private var decayF = 1.0
    private var releaseF = 1.0

    fun reset() {
        active = false
        level = 0.0
        lowpass = 0.0
    }

    fun trigger(note: Note, instrument: Instrument, index: Int, gateFrames: Long, tickFrames: Double) {
        inst = instrument
        instIndex = index
        send = instrument.delaySend
        t = 0
        gate = gateFrames.coerceAtLeast(1)
        pitch = note.pitch.toDouble()
        slideFrom = note.slideFrom?.toDouble() ?: pitch
        slideFrames = if (note.slideFrom != null) (tickFrames * 3).toLong() else 0
        arp = note.arp
        framesPerTick = tickFrames
        velocity = note.velocity
        attackF = (instrument.attack * sampleRate).coerceAtLeast(1.0)
        decayF = (instrument.decay * sampleRate).coerceAtLeast(1.0)
        releaseF = (instrument.release * sampleRate).coerceAtLeast(1.0)
        if (instrument.wave == Wave.KICK || instrument.wave == Wave.SNARE) phase = 0.0
        active = true
        updateControl()
    }

    private fun updateControl() {
        val i = inst ?: return
        val sec = t.toDouble() / sampleRate
        var m = pitch
        if (slideFrames > 0 && t < slideFrames) m = slideFrom + (pitch - slideFrom) * (t.toDouble() / slideFrames)
        arp?.let { m += it[((t / framesPerTick).toLong() % it.size).toInt()] }
        if (i.vibratoDepth > 0 && sec > i.vibratoDelay) {
            val since = sec - i.vibratoDelay
            m += i.vibratoDepth * sin(2 * PI * i.vibratoRate * since) * (since / 0.25).coerceAtMost(1.0)
        }
        if (i.pitchDrop != 0.0) m += i.pitchDrop * exp(-sec / i.pitchDropTime)
        inc = 440.0 * 2.0.pow((m - 69) / 12) / sampleRate
        duty = (i.duty + i.pwmDepth * sin(2 * PI * i.pwmRate * sec)).coerceIn(0.06, 0.94)
    }

    private fun envelope(i: Instrument): Double {
        val tt = t.toDouble()
        if (t < gate) {
            level = when {
                tt < attackF -> tt / attackF
                tt < attackF + decayF -> 1.0 - (1.0 - i.sustain) * ((tt - attackF) / decayF)
                else -> i.sustain
            }
            releaseLevel = level
            return level
        }
        val r = releaseLevel * (1.0 - (tt - gate) / releaseF)
        if (r <= 0.0 || releaseLevel <= 0.0005) {
            active = false
            return 0.0
        }
        level = r
        return r
    }

    private fun white(): Double {
        var x = noise
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        noise = x
        return x / 2147483648.0
    }

    private fun blep(p: Double, dt: Double): Double = when {
        p < dt -> { val x = p / dt; x + x - x * x - 1.0 }
        p > 1.0 - dt -> { val x = (p - 1.0) / dt; x * x + x + x + 1.0 }
        else -> 0.0
    }

    fun next(): Double {
        val i = inst ?: return 0.0
        if ((t and 15L) == 0L) updateControl()
        val env = envelope(i)
        if (!active) return 0.0
        val dt = inc.coerceIn(1e-7, 0.45)
        val raw = when (i.wave) {
            Wave.PULSE -> {
                var v = if (phase < duty) 1.0 else -1.0
                v += blep(phase, dt)
                var p2 = phase - duty
                if (p2 < 0) p2 += 1.0
                v -= blep(p2, dt)
                v
            }
            Wave.SAW -> 2.0 * phase - 1.0 - blep(phase, dt)
            Wave.TRIANGLE -> {
                val tri = if (phase < 0.5) 4.0 * phase - 1.0 else 3.0 - 4.0 * phase
                kotlin.math.floor(tri * 8.0) / 8.0 + 0.0625
            }
            Wave.SINE -> sin(2 * PI * phase)
            Wave.NOISE -> white()
            Wave.KICK -> sin(2 * PI * phase) + if (t < 40) 0.4 * white() else 0.0
            Wave.SNARE -> {
                val n = white()
                noiseLow += 0.35 * (n - noiseLow)
                val tone = if (phase < 0.5) 4.0 * phase - 1.0 else 3.0 - 4.0 * phase
                tone * (1.0 - i.noiseMix) + (n - noiseLow) * i.noiseMix * 1.6
            }
            Wave.HAT -> {
                val n = white()
                noiseLow += 0.6 * (n - noiseLow)
                (n - noiseLow) * 1.5
            }
        }
        phase += dt
        if (phase >= 1.0) phase -= 1.0
        lowpass += i.cutoff * (raw - lowpass)
        t++
        return lowpass * env * velocity * i.volume
    }
}
