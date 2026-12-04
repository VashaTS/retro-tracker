package pl.vashats.retrotracker.music

/**
 * The offline "radio": every UTC hour has its own endless chain of songs derived from the hour number,
 * so every phone running the app plays the same song at the same moment, with no network at all.
 */
object Station {
    class Tune(val seed: Long, val offsetSeconds: Double, val hour: Long, val index: Int)

    private val lengthCache = object : LinkedHashMap<Long, Double>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Double>?) = size > 128
    }

    fun seedFor(hour: Long, index: Int): Long = Rng.mix(hour * 7919L + index * 104729L + 0x5A7105L) and Serial.SEED_MASK

    private fun length(seed: Long): Double = synchronized(lengthCache) {
        lengthCache.getOrPut(seed) { SongGenerator.generate(seed).durationSeconds }
    }

    fun at(utcMillis: Long): Tune {
        val hour = Math.floorDiv(utcMillis, 3_600_000L)
        var t = (utcMillis - hour * 3_600_000L) / 1000.0
        var i = 0
        while (true) {
            val seed = seedFor(hour, i)
            val d = length(seed)
            if (t < d) return Tune(seed, t, hour, i)
            t -= d
            i++
        }
    }

    /** The song after [tune] in the schedule (it starts from the beginning). */
    fun after(tune: Tune): Tune = Tune(seedFor(tune.hour, tune.index + 1), 0.0, tune.hour, tune.index + 1)
}
