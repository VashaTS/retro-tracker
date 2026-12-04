package pl.vashats.retrotracker.music

/** Picks the instruments and playing styles of one song. Instrument index = channel index. */
class Sound(
    val instruments: List<Instrument>,
    val leadName: String,
    val arpStyle: String,
    val arpOctave: Int,
    val arpWithOctave: Boolean,
    val arpRetrigger: Int,
    val bassPattern: String,
    val bassPatternHook: String,
    val liftSecondHalf: Boolean,
    val drumStyle: String,
    val kick: List<Int>,
    val snare: List<Int>,
    val hats: List<Int>,
    val rollEighthsFirst: Boolean,
) {
    companion object {
        fun design(rng: Rng): Sound {
            val leadName = rng.weighted(listOf("pulse" to 0.4, "saw" to 0.25, "square" to 0.2, "flute" to 0.15))
            val vib = rng.range(0.12, 0.3)
            val lead = when (leadName) {
                "pulse" -> Instrument(
                    "pulse lead", Wave.PULSE, 0.30, pan = -0.12, duty = rng.pick(listOf(0.125, 0.25)),
                    pwmDepth = rng.range(0.0, 0.08), pwmRate = rng.range(0.2, 0.6), decay = 0.25, sustain = 0.65,
                    release = 0.1, cutoff = rng.range(0.6, 0.9), vibratoDepth = vib, delaySend = 0.35,
                )
                "saw" -> Instrument(
                    "saw lead", Wave.SAW, 0.28, pan = -0.12, decay = 0.3, sustain = 0.7, release = 0.12,
                    cutoff = rng.range(0.25, 0.45), vibratoDepth = vib, delaySend = 0.35,
                )
                "square" -> Instrument(
                    "square lead", Wave.PULSE, 0.27, pan = -0.12, duty = 0.5, decay = 0.2, sustain = 0.6,
                    release = 0.08, cutoff = rng.range(0.4, 0.7), vibratoDepth = vib, delaySend = 0.3,
                )
                else -> Instrument(
                    "flute", Wave.TRIANGLE, 0.42, pan = -0.12, attack = 0.02, decay = 0.3, sustain = 0.8,
                    release = 0.15, vibratoDepth = vib + 0.05, vibratoDelay = 0.12, delaySend = 0.4,
                )
            }
            val echo = lead.copy(name = "echo", pan = 0.55, cutoff = lead.cutoff * 0.7, delaySend = 0.15)

            val arpStyle = rng.weighted(listOf("tracker" to 0.45, "up" to 0.2, "updown" to 0.2, "down" to 0.05, "eighths" to 0.1))
            val arp = if (arpStyle == "tracker") Instrument(
                "chip arp", Wave.PULSE, 0.17, pan = -0.4, duty = rng.pick(listOf(0.5, 0.25)), decay = 0.15,
                sustain = rng.range(0.3, 0.6), release = 0.05, cutoff = 0.7, delaySend = 0.25,
            ) else Instrument(
                "pluck arp", Wave.PULSE, 0.2, pan = -0.4, duty = rng.pick(listOf(0.5, 0.25, 0.125)), decay = 0.11,
                sustain = 0.08, release = 0.04, cutoff = rng.range(0.4, 0.8), delaySend = 0.3,
            )

            val bassKind = rng.weighted(listOf("pulse" to 0.4, "saw" to 0.3, "triangle" to 0.3))
            val bass = when (bassKind) {
                "pulse" -> Instrument("pulse bass", Wave.PULSE, 0.32, duty = 0.5, decay = 0.18, sustain = 0.5, release = 0.04, cutoff = 0.3)
                "saw" -> Instrument("saw bass", Wave.SAW, 0.34, decay = 0.2, sustain = 0.5, release = 0.04, cutoff = 0.16)
                else -> Instrument("triangle bass", Wave.TRIANGLE, 0.45, decay = 0.25, sustain = 0.7, release = 0.03)
            }
            val padPwm = rng.chance(0.5)
            fun pad(pan: Double) = if (padPwm) Instrument(
                "pwm pad", Wave.PULSE, 0.09, pan = pan, duty = 0.5, pwmDepth = 0.3, pwmRate = rng.range(0.15, 0.5),
                attack = 0.25, decay = 0.6, sustain = 0.8, release = 0.5, cutoff = 0.2, delaySend = 0.2,
            ) else Instrument(
                "string pad", Wave.SAW, 0.09, pan = pan, attack = 0.3, decay = 0.6, sustain = 0.85, release = 0.6,
                cutoff = rng.range(0.07, 0.14), vibratoDepth = 0.06, vibratoRate = 4.0, vibratoDelay = 0.0, delaySend = 0.2,
            )
            val kick = Instrument("kick", Wave.KICK, 0.55, attack = 0.001, decay = 0.22, sustain = 0.0, release = 0.02, pitchDrop = 28.0, pitchDropTime = 0.025)
            val snare = Instrument("snare", Wave.SNARE, 0.34, pan = 0.08, attack = 0.001, decay = 0.17, sustain = 0.0, release = 0.03, pitchDrop = 10.0, pitchDropTime = 0.02, noiseMix = rng.range(0.6, 0.85), delaySend = 0.08)
            val hat = Instrument("hat", Wave.HAT, 0.16, pan = 0.25, attack = 0.001, decay = rng.range(0.03, 0.06), sustain = 0.0, release = 0.01)
            val crash = Instrument("crash", Wave.HAT, 0.15, pan = -0.2, attack = 0.001, decay = 1.1, sustain = 0.0, release = 0.2, cutoff = 0.8)

            val drumStyle = rng.weighted(listOf("four" to 0.45, "break" to 0.25, "electro" to 0.15, "half" to 0.15))
            val (k, sn) = when (drumStyle) {
                "four" -> listOf(0, 4, 8, 12) to listOf(4, 12)
                "break" -> listOf(0, 6, 10) to listOf(4, 12)
                "electro" -> listOf(0, 3, 8, 11) to listOf(4, 12)
                else -> listOf(0, 10) to listOf(8)
            }
            val hats = when (rng.weighted(listOf("offbeat" to 0.4, "eighths" to 0.35, "sixteenths" to 0.25))) {
                "offbeat" -> listOf(2, 6, 10, 14)
                "eighths" -> (0 until 16 step 2).toList()
                else -> (0 until 16).toList()
            }
            val bassPatterns = listOf("pump" to 0.3, "offbeat" to 0.2, "rolling" to 0.15, "drive" to 0.15, "gallop" to 0.1, "walk" to 0.1)
            val bassPattern = rng.weighted(bassPatterns)
            val bassHook = if (rng.chance(0.6)) bassPattern else rng.weighted(bassPatterns)

            return Sound(
                instruments = listOf(lead, echo, arp, bass, pad(-0.45), pad(0.0), pad(0.45), kick, snare, hat, crash),
                leadName = leadName,
                arpStyle = arpStyle,
                arpOctave = rng.pick(listOf(0, 0, 12)),
                arpWithOctave = rng.chance(0.4),
                arpRetrigger = rng.pick(listOf(16, 8, 4, 4)),
                bassPattern = bassPattern,
                bassPatternHook = bassHook,
                liftSecondHalf = rng.chance(0.4),
                drumStyle = drumStyle,
                kick = k,
                snare = sn,
                hats = hats,
                rollEighthsFirst = rng.chance(0.5),
            )
        }
    }
}
