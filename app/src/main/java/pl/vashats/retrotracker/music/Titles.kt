package pl.vashats.retrotracker.music

/** Made-up demoscene-style credits for each song. All names are invented. */
object Titles {
    private val groupA = listOf(
        "Neon", "Cobalt", "Vortex", "Static", "Zero", "Crystal", "Phantom", "Hex", "Delta", "Binary",
        "Quantum", "Cyber", "Nova", "Ghost", "Iron", "Silent", "Pixel", "Chrome", "Solar", "Lunar",
        "Echo", "Nitro", "Turbo", "Frost", "Velvet", "Omega", "Alpha", "Prism", "Vector", "Raster",
    )
    private val groupB = listOf(
        "Crew", "Team", "Force", "Division", "Syndicate", "Collective", "Squad", "Labs", "Core",
        "Society", "Alliance", "Circle", "Unit", "Brigade", "Works", "Group", "Union", "Project",
    )
    private val adjectives = listOf(
        "Midnight", "Electric", "Frozen", "Endless", "Golden", "Hidden", "Broken", "Infinite", "Silver",
        "Digital", "Crimson", "Distant", "Northern", "Lost", "Restless", "Velvet", "Hyper", "Secret",
        "Last", "Burning", "Glass", "Paper", "Neon", "Atomic", "Lonely", "Analog", "Orbital", "Liquid",
    )
    private val nouns = listOf(
        "Protocol", "Horizon", "Memory", "Signal", "Skyline", "Voyage", "Circuit", "Dream", "Machine",
        "Garden", "Engine", "Satellite", "Highway", "Cascade", "Mirage", "Paradise", "Frontier", "Tide",
        "Arcade", "Lights", "Ocean", "Pulse", "Galaxy", "Weekend", "Sunrise", "Rain", "Heartbeat", "Waves",
    )
    private val apps = listOf(
        "Pixel Studio", "Disk Doctor", "Wave Editor", "Font Factory", "Photo Lab", "Map Maker",
        "Sound Forge Lite", "Net Commander", "Code Painter", "Tape Deck", "Archive Master", "3D Planet",
        "Desktop Clock", "Tiny Paint", "Story Writer", "Beat Box", "Star Atlas", "Cloud Notes",
    )
    private val tags = listOf("intro", "chip disk", "demo", "music disk", "loader", "party intro", "trackmo")

    fun make(rng: Rng): Triple<String, String, String> {
        val group = "${rng.pick(groupA)} ${rng.pick(groupB)}"
        val title = when (rng.int(0, 5)) {
            0 -> "${rng.pick(adjectives)} ${rng.pick(nouns)}"
            1 -> "${rng.pick(nouns)} ${rng.int(2, 99)}"
            2 -> "${rng.pick(adjectives)} ${rng.pick(nouns)} Part ${rng.pick(listOf("II", "III", "IV", "2", "3"))}"
            3 -> "The ${rng.pick(adjectives)} ${rng.pick(nouns)}"
            4 -> "${rng.pick(nouns)} of the ${rng.pick(adjectives)} ${rng.pick(nouns)}"
            else -> "${rng.pick(adjectives)} ${rng.pick(nouns)} '${rng.int(90, 99)}"
        }
        val release = "${rng.pick(apps)} ${rng.int(1, 9)}.${rng.int(0, 9)} ${rng.pick(tags)}"
        return Triple(title, group, release)
    }
}
