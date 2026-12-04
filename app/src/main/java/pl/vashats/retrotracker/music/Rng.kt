package pl.vashats.retrotracker.music

/**
 * Small deterministic PRNG (SplitMix64). Every song is a pure function of its seed,
 * so the same serial always produces exactly the same notes and the same audio.
 */
class Rng(seed: Long) {
    private var state: Long = seed

    fun nextLong(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * M1
        z = (z xor (z ushr 27)) * M2
        return z xor (z ushr 31)
    }

    /** Uniform double in [0, 1). */
    fun nextDouble(): Double = (nextLong() ushr 11).toDouble() * (1.0 / (1L shl 53))

    /** Uniform int in [lo, hi] (inclusive). */
    fun int(lo: Int, hi: Int): Int {
        require(hi >= lo)
        return lo + ((nextLong() ushr 1) % (hi - lo + 1).toLong()).toInt()
    }

    fun chance(p: Double): Boolean = nextDouble() < p

    fun range(lo: Double, hi: Double): Double = lo + (hi - lo) * nextDouble()

    fun <T> pick(items: List<T>): T = items[int(0, items.size - 1)]

    fun <T> weighted(items: List<Pair<T, Double>>): T {
        val total = items.sumOf { it.second }
        var r = nextDouble() * total
        for ((value, weight) in items) {
            r -= weight
            if (r < 0) return value
        }
        return items.last().first
    }

    /** An independent stream derived from this one, so adding a feature doesn't shift everything else. */
    fun fork(salt: String): Rng {
        var h = nextLong()
        for (c in salt) h = (h xor c.code.toLong()) * 0x100000001B3L
        return Rng(mix(h))
    }

    companion object {
        private val GOLDEN = 0x9E3779B97F4A7C15uL.toLong()
        private val M1 = 0xBF58476D1CE4E5B9uL.toLong()
        private val M2 = 0x94D049BB133111EBuL.toLong()

        fun mix(x: Long): Long = Rng(x).nextLong()
    }
}
