package pl.vashats.retrotracker.music

/**
 * A song's seed written as a 15-character code, XXXXX-XXXXX-XXXXX: 60 bits of seed plus a 15-bit check,
 * in Crockford base32 (no I, L, O or U, so it is easy to read out loud and type back in).
 */
object Serial {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val SEED_MASK: Long = (1L shl 60) - 1

    fun encode(seed: Long): String {
        val s = seed and SEED_MASK
        val check = checksum(s).toLong()
        val sb = StringBuilder()
        for (i in 11 downTo 0) sb.append(ALPHABET[((s ushr (i * 5)) and 31).toInt()])
        for (i in 2 downTo 0) sb.append(ALPHABET[((check ushr (i * 5)) and 31).toInt()])
        return sb.substring(0, 5) + "-" + sb.substring(5, 10) + "-" + sb.substring(10, 15)
    }

    /** Parses a serial (dashes, spaces and case don't matter); null when it is malformed or the check fails. */
    fun decode(text: String): Long? {
        val clean = text.uppercase().filter { !it.isWhitespace() && it != '-' }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
        if (clean.size != 15) return null
        var seed = 0L
        var check = 0L
        for ((i, c) in clean.withIndex()) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            if (i < 12) seed = (seed shl 5) or v.toLong() else check = (check shl 5) or v.toLong()
        }
        return if (checksum(seed).toLong() == check) seed else null
    }

    private fun checksum(seed: Long): Int = ((Rng.mix(seed xor 0x5E41A1L) ushr 49) and 0x7FFF).toInt()
}
