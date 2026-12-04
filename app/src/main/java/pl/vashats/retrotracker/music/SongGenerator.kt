package pl.vashats.retrotracker.music

/**
 * Writes a whole multi-channel tracker song from a seed: tempo, key and mode, two chord progressions,
 * a song form (intro / theme / hook / break / outro), a lead melody built from repeated and varied
 * two-bar motifs, a ping-pong echo of the lead, chip arpeggios, a pumping bass, a three-voice pad
 * and a drum kit. The result is pure data ([Song]); [SongRenderer] turns it into PCM.
 */
object SongGenerator {
    const val ROWS_PER_BEAT = 4
    const val ROWS_PER_BAR = 16

    const val LEAD = 0
    const val ECHO = 1
    const val ARP = 2
    const val BASS = 3
    const val PAD1 = 4
    const val PAD2 = 5
    const val PAD3 = 6
    const val KICK = 7
    const val SNARE = 8
    const val HAT = 9
    const val CRASH = 10
    val CHANNEL_NAMES = listOf("lead", "echo", "arp", "bass", "pad", "pad", "pad", "kick", "snare", "hat", "crash")

    private enum class Layer { LEAD, ECHO, ARP, BASS, PAD, DRUMS, HATS }

    private class Section(
        val name: String,
        val bars: Int,
        val layers: Set<Layer>,
        val progression: List<Chord>,
        val theme: Int,
        val roll: Boolean,
        val liftOctave: Boolean = false,
    ) {
        var startBar = 0
    }

    private class MelNote(val step: Int, val length: Int, val degree: Int)

    private val TEMPOS = listOf(
        125 to 3.0, 128 to 1.4, 130 to 1.4, 132 to 0.8, 135 to 1.4, 138 to 0.8, 140 to 1.3,
        145 to 0.9, 150 to 0.9, 160 to 0.5, 170 to 0.35, 120 to 0.7, 115 to 0.3,
    )
    private val MODES = listOf(
        Mode.AEOLIAN to 0.32, Mode.HARMONIC_MINOR to 0.13, Mode.DORIAN to 0.12, Mode.PHRYGIAN to 0.07,
        Mode.IONIAN to 0.2, Mode.MIXOLYDIAN to 0.1, Mode.LYDIAN to 0.06,
    )
    private val MINOR_PROGRESSIONS = listOf(
        intArrayOf(0, 5, 2, 6), intArrayOf(0, 3, 5, 4), intArrayOf(0, 6, 5, 6), intArrayOf(5, 6, 0, 0),
        intArrayOf(0, 4, 5, 3), intArrayOf(0, 5, 3, 4), intArrayOf(0, 2, 5, 6), intArrayOf(0, 3, 6, 2),
        intArrayOf(5, 3, 0, 4), intArrayOf(0, 6, 5, 4), intArrayOf(0, 5, 6, 4), intArrayOf(3, 4, 0, 5),
        intArrayOf(0, 0, 5, 6), intArrayOf(0, 3, 0, 4),
    )
    private val MAJOR_PROGRESSIONS = listOf(
        intArrayOf(0, 4, 5, 3), intArrayOf(5, 3, 0, 4), intArrayOf(0, 5, 3, 4), intArrayOf(0, 3, 4, 4),
        intArrayOf(0, 2, 3, 4), intArrayOf(3, 4, 2, 5), intArrayOf(0, 4, 3, 4), intArrayOf(0, 3, 0, 4),
        intArrayOf(3, 0, 4, 5), intArrayOf(0, 1, 3, 0), intArrayOf(0, 5, 1, 4),
    )

    fun generate(seed: Long): Song {
        val songSeed = seed and Serial.SEED_MASK
        val rng = Rng(songSeed xor 0x2B992DDFA23249D6L)
        val bpm = rng.weighted(TEMPOS)
        val ticksPerRow = rng.weighted(listOf(6 to 0.55, 3 to 0.25, 4 to 0.2))
        val scale = Scale(rng.int(0, 11), rng.weighted(MODES))
        val chordBars = if (rng.chance(0.2)) 2 else 1

        val progA = progression(rng.fork("progA"), scale)
        var progB = progression(rng.fork("progB"), scale)
        var tries = 0
        while (progB.map { it.degree } == progA.map { it.degree } && tries++ < 6) progB = progression(rng.fork("progB$tries"), scale)

        val sound = Sound.design(rng.fork("sound"))
        val melodies = listOf(
            phrase(rng.fork("melA"), rng.int(5, 8)),
            phrase(rng.fork("melB"), rng.int(6, 9)),
        )
        val sections = form(rng.fork("form"), progA, progB)
        var bar = 0
        for (s in sections) { s.startBar = bar; bar += s.bars }
        val totalBars = bar
        val totalRows = totalBars * ROWS_PER_BAR

        fun chordAt(section: Section, barInSection: Int): Chord =
            section.progression[(barInSection / chordBars) % section.progression.size]

        val notes = List(CHANNEL_NAMES.size) { mutableListOf<Note>() }
        val place = rng.fork("place")

        // ---- lead + echo ----
        val slideChance = if (sound.leadName == "saw" || sound.leadName == "flute") 0.18 else 0.06
        val echoDelay = place.weighted(listOf(3 to 0.6, 6 to 0.25, 2 to 0.15))
        val echoUp = place.chance(0.25)
        var prevLead: Int? = null
        for (s in sections) {
            if (Layer.LEAD !in s.layers) { prevLead = null; continue }
            val mel = melodies[s.theme]
            for (b in 0 until s.bars) {
                val phraseBar = b % 8
                val repetition = b / 8
                val chord = chordAt(s, b)
                val lift = if (s.liftOctave || (repetition % 2 == 1 && s.theme == 1 && sound.liftSecondHalf)) 7 else 0
                for (m in mel) {
                    if (m.step / ROWS_PER_BAR != phraseBar) continue
                    var degree = m.degree + lift
                    if (m.step % 4 == 0 || m.length >= 4) degree = snap(degree, chord)
                    val pitch = scale.midi(degree).coerceIn(55, 96)
                    val row = (s.startBar + b) * ROWS_PER_BAR + (m.step % ROWS_PER_BAR)
                    val end = (s.startBar + s.bars) * ROWS_PER_BAR
                    val length = m.length.coerceAtMost(end - row)
                    val slide = prevLead?.takeIf { kotlin.math.abs(it - pitch) in 1..5 && place.chance(slideChance) }
                    val accent = if (m.step % 4 == 0) 1.0 else 0.85
                    notes[LEAD] += Note(row, length, pitch, accent, slideFrom = slide)
                    prevLead = pitch
                    if (Layer.ECHO in s.layers && row + echoDelay < totalRows) {
                        notes[ECHO] += Note(row + echoDelay, length, pitch + if (echoUp) 12 else 0, 0.55 * accent)
                    }
                }
            }
        }
        // echo also tails into sections where only the echo layer plays (outro ghost)
        for (s in sections) {
            if (Layer.ECHO !in s.layers || Layer.LEAD in s.layers) continue
            val mel = melodies[0]
            for (b in 0 until s.bars) {
                val chord = chordAt(s, b)
                for (m in mel) {
                    if (m.step / ROWS_PER_BAR != b % 8 || m.step % 2 != 0) continue
                    val row = (s.startBar + b) * ROWS_PER_BAR + (m.step % ROWS_PER_BAR)
                    notes[ECHO] += Note(row, m.length, scale.midi(snap(m.degree, chord)).coerceIn(55, 96), 0.4)
                }
            }
        }

        // ---- arp ----
        for (s in sections) {
            if (Layer.ARP !in s.layers) continue
            for (b in 0 until s.bars) {
                val chord = chordAt(s, b)
                val base = (if (chord.rootPc < 5) 60 else 48) + chord.rootPc + sound.arpOctave
                val barRow = (s.startBar + b) * ROWS_PER_BAR
                when (sound.arpStyle) {
                    "tracker" -> {
                        val offsets = if (chord.intervals.size > 3 || sound.arpWithOctave) intArrayOf(0, chord.intervals[1], chord.intervals[2], 12)
                        else intArrayOf(0, chord.intervals[1], chord.intervals[2])
                        val stepRows = sound.arpRetrigger
                        for (r in 0 until ROWS_PER_BAR step stepRows) {
                            notes[ARP] += Note(barRow + r, stepRows, base, if (r % 4 == 0) 0.9 else 0.75, arp = offsets)
                        }
                    }
                    else -> {
                        val tones = chord.intervals.toList() + (chord.intervals[0] + 12)
                        val order = when (sound.arpStyle) {
                            "up" -> tones.indices.toList()
                            "down" -> tones.indices.reversed().toList()
                            else -> tones.indices.toList() + tones.indices.reversed().toList().drop(1).dropLast(1)
                        }
                        val stepRows = if (sound.arpStyle == "eighths") 2 else 1
                        var i = 0
                        for (r in 0 until ROWS_PER_BAR step stepRows) {
                            val t = tones[order[i++ % order.size]]
                            notes[ARP] += Note(barRow + r, stepRows, base + t, if (r % 4 == 0) 1.0 else 0.7)
                        }
                    }
                }
            }
        }

        // ---- bass ----
        for (s in sections) {
            if (Layer.BASS !in s.layers) continue
            val pattern = if (s.theme == 1) sound.bassPatternHook else sound.bassPattern
            for (b in 0 until s.bars) {
                val chord = chordAt(s, b)
                val root = 36 + chord.rootPc
                val barRow = (s.startBar + b) * ROWS_PER_BAR
                for (hit in bassPattern(pattern)) {
                    val pitch = root + when (hit[2]) { 1 -> 12; 2 -> chord.intervals[2]; else -> 0 }
                    notes[BASS] += Note(barRow + hit[0], hit[1], pitch, if (hit[0] % 4 == 0) 1.0 else 0.8)
                }
            }
        }

        // ---- pad ----
        for (s in sections) {
            if (Layer.PAD !in s.layers) continue
            var b = 0
            while (b < s.bars) {
                val chord = chordAt(s, b)
                val len = (minOf(chordBars - (b % chordBars), s.bars - b)) * ROWS_PER_BAR
                val tones = if (chord.intervals.size > 3) chord.intervals.drop(1) else chord.intervals.toList()
                for ((v, t) in tones.withIndex()) {
                    var p = chord.rootPc + t
                    while (p < 55) p += 12
                    while (p > 67) p -= 12
                    notes[PAD1 + v] += Note((s.startBar + b) * ROWS_PER_BAR, len, p, 0.8)
                }
                b += len / ROWS_PER_BAR
            }
        }

        // ---- drums ----
        var prevHadDrums = false
        for ((si, s) in sections.withIndex()) {
            val drums = Layer.DRUMS in s.layers
            val hats = Layer.HATS in s.layers || drums
            val nextHasDrums = sections.getOrNull(si + 1)?.layers?.contains(Layer.DRUMS) == true
            for (b in 0 until s.bars) {
                val barRow = (s.startBar + b) * ROWS_PER_BAR
                val lastBar = b == s.bars - 1
                val rollBar = lastBar && s.roll && nextHasDrums
                val fillBar = drums && !rollBar && b % 8 == 7 && !(lastBar && !nextHasDrums)
                if (drums && b == 0 && (!prevHadDrums || s.theme == 1)) {
                    notes[CRASH] += Note(barRow, 16, 90, 1.0)
                }
                if (drums) {
                    for (k in sound.kick) if (!(fillBar && k > 8)) notes[KICK] += Note(barRow + k, 2, 36, if (k % 4 == 0) 1.0 else 0.85)
                    if (!fillBar) for (sn in sound.snare) notes[SNARE] += Note(barRow + sn, 2, 50, 1.0)
                    else for ((i, sn) in listOf(4, 10, 12, 13, 14, 15).withIndex()) notes[SNARE] += Note(barRow + sn, 1, 50, 0.6 + 0.08 * i)
                }
                if (rollBar) {
                    val steps = if (sound.rollEighthsFirst) listOf(0, 2, 4, 6, 8, 9, 10, 11, 12, 13, 14, 15) else (0 until 16).toList()
                    for (r in steps) notes[SNARE] += Note(barRow + r, 1, 50, 0.3 + 0.7 * r / 15.0)
                }
                if (hats) {
                    for (h in sound.hats) notes[HAT] += Note(barRow + h, 1, 90, if (h % 4 == 2) 0.9 else 0.5)
                }
            }
            prevHadDrums = drums
        }

        val outro = sections.last()
        val fadeStart = (outro.startBar + outro.bars / 2) * ROWS_PER_BAR

        val channels = notes.mapIndexed { i, list ->
            Channel(CHANNEL_NAMES[i], i, list.sortedBy { it.row })
        }
        val (title, group, release) = Titles.make(rng.fork("titles"))
        val info = SongInfo(
            title = title,
            group = group,
            release = release,
            year = rng.fork("year").int(1994, 2005),
            key = scale.name,
            style = "${sound.leadName} lead, ${sound.arpStyle} arp, ${sound.drumStyle} beat",
            form = sections.joinToString(" ") { it.name },
        )
        return Song(songSeed, info, bpm, ticksPerRow, totalRows, fadeStart, sound.instruments, channels)
    }

    private fun progression(rng: Rng, scale: Scale): List<Chord> {
        val degrees = rng.pick(if (scale.mode.minor) MINOR_PROGRESSIONS else MAJOR_PROGRESSIONS)
        return degrees.map { d ->
            val kind = rng.weighted(listOf(ChordKind.TRIAD to 0.72, ChordKind.SUS2 to 0.1, ChordKind.SUS4 to 0.08, ChordKind.SEVENTH to 0.1))
            Chord.build(scale, d, kind)
        }
    }

    private fun form(rng: Rng, a: List<Chord>, b: List<Chord>): List<Section> {
        val full = setOf(Layer.LEAD, Layer.ECHO, Layer.BASS, Layer.DRUMS, Layer.HATS, Layer.ARP, Layer.PAD)
        val list = mutableListOf<Section>()
        val intro = mutableSetOf(Layer.PAD, Layer.ARP)
        if (rng.chance(0.45)) intro += Layer.BASS
        if (rng.chance(0.5)) intro += Layer.HATS
        list += Section("intro", if (rng.chance(0.5)) 8 else 4, intro, a, 0, roll = true)
        val theme = full.toMutableSet()
        if (rng.chance(0.35)) theme -= Layer.ARP
        if (rng.chance(0.4)) theme -= Layer.PAD
        list += Section("theme", 16, theme, a, 0, roll = false)
        list += Section("hook", 16, full, b, 1, roll = rng.chance(0.5))
        val brk = mutableSetOf(Layer.PAD, Layer.ARP)
        if (rng.chance(0.5)) { brk += Layer.LEAD; brk += Layer.ECHO }
        if (rng.chance(0.4)) brk += Layer.BASS
        list += Section("break", 8, brk, if (rng.chance(0.5)) a else b, 0, roll = true)
        if (rng.chance(0.7)) list += Section("theme", if (rng.chance(0.5)) 8 else 16, full, a, 0, roll = rng.chance(0.4))
        list += Section("hook", 16, full, b, 1, roll = false)
        if (rng.chance(0.35)) list += Section("hook", 16, full, b, 1, roll = false, liftOctave = true)
        val outro = mutableSetOf(Layer.PAD, Layer.ARP, Layer.ECHO)
        if (rng.chance(0.5)) outro += Layer.HATS
        list += Section("outro", 8, outro, a, 0, roll = false)
        return list
    }

    /** An 8-bar (128-step) melody: motif, variation, motif, cadence. */
    private fun phrase(rng: Rng, center: Int): List<MelNote> {
        val style = rng.weighted(listOf("straight" to 0.45, "dotted" to 0.3, "busy" to 0.25))
        fun rhythm(r: Rng): BooleanArray {
            val on = BooleanArray(32)
            for (i in 0 until 32) {
                on[i] = when (style) {
                    "dotted" -> (i % 16 in setOf(0, 3, 6, 8, 11, 14) && r.chance(0.9)) || r.chance(0.06)
                    "busy" -> r.chance(when { i % 4 == 0 -> 0.95; i % 2 == 0 -> 0.75; else -> 0.45 })
                    else -> r.chance(when { i % 4 == 0 -> 0.9; i % 2 == 0 -> 0.55; else -> 0.15 })
                }
            }
            on[0] = true
            return on
        }
        fun walk(r: Rng, count: Int, start: Int): IntArray {
            val out = IntArray(count)
            var d = start
            for (i in 0 until count) {
                out[i] = d
                val step = r.weighted(listOf(0 to 0.14, 1 to 0.24, -1 to 0.24, 2 to 0.12, -2 to 0.12, 3 to 0.05, -3 to 0.05, 4 to 0.02, -4 to 0.02))
                d += step
                if (d < center - 4) d = center - 4 + (center - 4 - d)
                if (d > center + 8) d = center + 8 - (d - center - 8)
            }
            return out
        }
        fun notesOf(on: BooleanArray, degrees: IntArray, offset: Int, staccato: Double, r: Rng): List<MelNote> {
            val idx = on.indices.filter { on[it] }
            return idx.mapIndexed { n, step ->
                val next = idx.getOrNull(n + 1) ?: 32
                var len = next - step
                if (len > 2 && r.chance(staccato)) len = maxOf(1, len / 2)
                MelNote(offset + step, len, degrees[n % degrees.size])
            }
        }
        val staccato = rng.range(0.05, 0.35)
        val rh = rhythm(rng)
        val count = rh.count { it }
        val pitches = walk(rng, count, center + rng.pick(listOf(0, 2, 4)))
        val motif = notesOf(rh, pitches, 0, staccato, rng)

        // variation: same first bar, new second bar
        val rh2 = rh.copyOf()
        val tail = rhythm(rng)
        for (i in 16 until 32) rh2[i] = tail[i]
        rh2[16] = true
        val firstBarCount = rh.take(16).count { it }
        val p2 = IntArray(rh2.count { it }) { i -> if (i < firstBarCount) pitches[i] else 0 }
        val tailWalk = walk(rng, p2.size - firstBarCount, pitches[firstBarCount - 1] + rng.pick(listOf(-2, -1, 1, 2)))
        for (i in tailWalk.indices) p2[firstBarCount + i] = tailWalk[i]
        val variation = notesOf(rh2, p2, 32, staccato, rng)

        // cadence: first bar again, then land on a long chord tone
        val first = motif.filter { it.step < 16 }.map { MelNote(it.step + 96, it.length, it.degree) }
        val landing = rng.pick(listOf(center - center % 7, center - center % 7 + 7, center - center % 7 + 4)).let { if (it < center - 4) it + 7 else it }
        val cadence = first + listOf(
            MelNote(112, 2, landing + rng.pick(listOf(1, 2, -1))),
            MelNote(114, 2, landing + rng.pick(listOf(1, -1, 0))),
            MelNote(116, 12, landing),
        )
        val trimmedFirst = cadence.filter { it.step < 112 }.map { if (it.step + it.length > 112) MelNote(it.step, 112 - it.step, it.degree) else it }
        return motif + variation + motif.map { MelNote(it.step + 64, it.length, it.degree) } + trimmedFirst + cadence.filter { it.step >= 112 }
    }

    private fun snap(degree: Int, chord: Chord): Int {
        for (o in intArrayOf(0, -1, 1, -2, 2)) if (chord.contains(degree + o)) return degree + o
        return degree
    }

    /** Bass hits as [step, length, kind] where kind 0 = root, 1 = octave, 2 = fifth. */
    private fun bassPattern(name: String): List<IntArray> = when (name) {
        "pump" -> (0 until 8).map { intArrayOf(it * 2, 2, it % 2) }
        "offbeat" -> listOf(intArrayOf(0, 1, 0)) + (0 until 4).map { intArrayOf(it * 4 + 2, 2, 0) }
        "rolling" -> (0 until 16).filter { it % 4 != 0 }.map { intArrayOf(it, 1, if (it % 4 == 2) 1 else 0) }
        "drive" -> (0 until 16).map { intArrayOf(it, 1, if (it % 8 == 6) 1 else 0) }
        "gallop" -> listOf(0, 3, 6, 8, 11, 14).map { intArrayOf(it, if (it == 6 || it == 14) 2 else 3, if (it == 8) 1 else 0) }
        else -> listOf(intArrayOf(0, 4, 0), intArrayOf(4, 4, 2), intArrayOf(8, 4, 1), intArrayOf(12, 4, 2)) // walk
    }
}
