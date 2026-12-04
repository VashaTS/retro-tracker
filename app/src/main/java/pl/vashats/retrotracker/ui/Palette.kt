package pl.vashats.retrotracker.ui

data class Palette(
    val name: String,
    val accent: Int,
    val accent2: Int,
    val text: Int,
    val dim: Int,
    val panel: Int,
    val bg: Int,
)

object Palettes {
    val all = listOf(
        Palette("Cobalt", 0xFF4FA3FF.toInt(), 0xFFB4DAFF.toInt(), 0xFFE6F1FF.toInt(), 0xFF6F86A3.toInt(), 0xE00B1626.toInt(), 0xFF050A12.toInt()),
        Palette("Phosphor", 0xFF39FF6A.toInt(), 0xFFB6FFC8.toInt(), 0xFFD9FFE2.toInt(), 0xFF4F8F60.toInt(), 0xE0061509.toInt(), 0xFF020803.toInt()),
        Palette("Amber", 0xFFFFB000.toInt(), 0xFFFFE08A.toInt(), 0xFFFFF0CC.toInt(), 0xFF9C7A3C.toInt(), 0xE0181003.toInt(), 0xFF0A0601.toInt()),
        Palette("Ember", 0xFFFF6A2B.toInt(), 0xFFFFC07A.toInt(), 0xFFFFE9DC.toInt(), 0xFFA0674E.toInt(), 0xE01A0A05.toInt(), 0xFF0B0402.toInt()),
        Palette("Ultraviolet", 0xFFB46BFF.toInt(), 0xFFE2C4FF.toInt(), 0xFFF2E8FF.toInt(), 0xFF7F6A99.toInt(), 0xE0130A1F.toInt(), 0xFF07040C.toInt()),
        Palette("Crimson", 0xFFFF3B55.toInt(), 0xFFFFA3B0.toInt(), 0xFFFFE6EA.toInt(), 0xFF9C5A64.toInt(), 0xE01A0609.toInt(), 0xFF0B0204.toInt()),
        Palette("Silver", 0xFFC9D1D9.toInt(), 0xFFFFFFFF.toInt(), 0xFFF2F4F6.toInt(), 0xFF7D858D.toInt(), 0xE0121416.toInt(), 0xFF070809.toInt()),
    )

    fun byName(name: String?): Palette = all.firstOrNull { it.name == name } ?: all[0]
}

enum class Backdrop(val label: String) { PLASMA("plasma"), STARS("stars"), TUNNEL("tunnel"), RAIN("rain"), FIRE("fire"), OFF("off") }
