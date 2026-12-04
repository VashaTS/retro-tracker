package pl.vashats.retrotracker.music

enum class Mode(val label: String, val steps: IntArray, val minor: Boolean) {
    AEOLIAN("minor", intArrayOf(0, 2, 3, 5, 7, 8, 10), true),
    HARMONIC_MINOR("harmonic minor", intArrayOf(0, 2, 3, 5, 7, 8, 11), true),
    DORIAN("dorian", intArrayOf(0, 2, 3, 5, 7, 9, 10), true),
    PHRYGIAN("phrygian", intArrayOf(0, 1, 3, 5, 7, 8, 10), true),
    IONIAN("major", intArrayOf(0, 2, 4, 5, 7, 9, 11), false),
    MIXOLYDIAN("mixolydian", intArrayOf(0, 2, 4, 5, 7, 9, 10), false),
    LYDIAN("lydian", intArrayOf(0, 2, 4, 6, 7, 9, 11), false),
}

val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

class Scale(val tonic: Int, val mode: Mode) {
    /** MIDI note of the tonic used as degree 0 for melodies (kept roughly around F#3..F4). */
    val rootMidi: Int = if (tonic < 6) 60 + tonic else 48 + tonic

    fun midi(degree: Int): Int {
        val octave = Math.floorDiv(degree, 7)
        val index = Math.floorMod(degree, 7)
        return rootMidi + octave * 12 + mode.steps[index]
    }

    fun pitchClass(degree: Int): Int = (tonic + mode.steps[Math.floorMod(degree, 7)]) % 12

    val name: String get() = "${NOTE_NAMES[tonic]} ${mode.label}"
}

enum class ChordKind { TRIAD, SUS2, SUS4, SEVENTH }

/**
 * A chord built on a scale degree. [degrees] are the scale degrees (mod 7) of its tones, used to
 * keep the melody on chord tones; [intervals] are semitones above [rootPc] used by bass, pad and arp.
 */
class Chord(val degree: Int, val rootPc: Int, val intervals: IntArray, val degrees: IntArray, val symbol: String) {
    fun contains(scaleDegree: Int): Boolean = degrees.contains(Math.floorMod(scaleDegree, 7))

    companion object {
        private val NUMERALS = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")
        private val MAJOR = Mode.IONIAN.steps

        fun build(scale: Scale, degree: Int, kind: ChordKind): Chord {
            val d = Math.floorMod(degree, 7)
            val root = scale.mode.steps[d]
            fun semis(offset: Int): Int {
                val i = d + offset
                val s = scale.mode.steps[i % 7] + 12 * (i / 7)
                return s - root
            }
            var third = semis(2)
            var fifth = semis(4)
            if (fifth == 6) fifth = 7 // no diminished triads: keeps the chip harmony bright
            val degrees: IntArray
            val intervals: IntArray
            var suffix = ""
            when (kind) {
                ChordKind.SUS2 -> {
                    intervals = intArrayOf(0, semis(1), fifth); degrees = intArrayOf(d, (d + 1) % 7, (d + 4) % 7); suffix = "sus2"
                }
                ChordKind.SUS4 -> {
                    val four = semis(3)
                    intervals = intArrayOf(0, if (four == 6) 5 else four, fifth); degrees = intArrayOf(d, (d + 3) % 7, (d + 4) % 7); suffix = "sus4"
                }
                ChordKind.SEVENTH -> {
                    intervals = intArrayOf(0, third, fifth, semis(6)); degrees = intArrayOf(d, (d + 2) % 7, (d + 4) % 7, (d + 6) % 7); suffix = "7"
                }
                ChordKind.TRIAD -> {
                    intervals = intArrayOf(0, third, fifth); degrees = intArrayOf(d, (d + 2) % 7, (d + 4) % 7)
                }
            }
            if (third !in 3..4) third = 3
            val accidental = when {
                root < MAJOR[d] -> "b"
                root > MAJOR[d] -> "#"
                else -> ""
            }
            val numeral = if (third == 3 && kind != ChordKind.SUS2 && kind != ChordKind.SUS4) NUMERALS[d].lowercase() else NUMERALS[d]
            return Chord(d, scale.pitchClass(d), intervals, degrees, accidental + numeral + suffix)
        }
    }
}
