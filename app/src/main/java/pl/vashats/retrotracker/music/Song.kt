package pl.vashats.retrotracker.music

enum class Wave { PULSE, SAW, TRIANGLE, SINE, NOISE, KICK, SNARE, HAT }

/** A tracker-style instrument: one oscillator, an ADSR envelope and a few classic effects. */
data class Instrument(
    val name: String,
    val wave: Wave,
    val volume: Double,
    val pan: Double = 0.0,
    val duty: Double = 0.5,
    val pwmDepth: Double = 0.0,
    val pwmRate: Double = 0.0,
    val attack: Double = 0.003,
    val decay: Double = 0.2,
    val sustain: Double = 0.7,
    val release: Double = 0.08,
    val cutoff: Double = 1.0,
    val vibratoDepth: Double = 0.0,
    val vibratoRate: Double = 5.5,
    val vibratoDelay: Double = 0.2,
    val pitchDrop: Double = 0.0,
    val pitchDropTime: Double = 0.03,
    val noiseMix: Double = 0.0,
    val delaySend: Double = 0.0,
)

/**
 * One note on a channel. [row] and [length] are in tracker rows (a row is a 16th note).
 * [arp] are semitone offsets cycled every tracker tick (the classic 0xy arpeggio effect).
 */
class Note(
    val row: Int,
    val length: Int,
    val pitch: Int,
    val velocity: Double,
    val arp: IntArray? = null,
    val slideFrom: Int? = null,
    val instrument: Int = -1,
)

class Channel(val name: String, val instrument: Int, val notes: List<Note>)

data class SongInfo(
    val title: String,
    val group: String,
    val release: String,
    val year: Int,
    val key: String,
    val style: String,
    val form: String,
)

class Song(
    val seed: Long,
    val info: SongInfo,
    val bpm: Int,
    val ticksPerRow: Int,
    val totalRows: Int,
    val fadeStartRow: Int,
    val instruments: List<Instrument>,
    val channels: List<Channel>,
) {
    val serial: String get() = Serial.encode(seed)
    val secondsPerRow: Double get() = 60.0 / (bpm * SongGenerator.ROWS_PER_BEAT)
    val durationSeconds: Double get() = totalRows * secondsPerRow
    val activeChannels: Int get() = channels.count { it.notes.isNotEmpty() }
    val noteCount: Int get() = channels.sumOf { it.notes.size }
}
