package com.sneakyutils.build

/** How the menu looks in one district: its pictures ([index]) and the colours of the text on them. */
internal data class BuildTheme(val id: String, val index: Int, val heading: Int, val label: Int, val dull: Int)

/** Written by tools/build-mode/build.py. Don't edit. */
internal object BuildThemes {
    private val ALL = listOf(
        BuildTheme("default", 0, 0xFFD978, 0xFFEEC2, 0xAAA8A7),
        BuildTheme("brickton", 1, 0x9AE6C8, 0xD2F4E6, 0xACA3A3),
        BuildTheme("brightvale", 2, 0xFFE9A0, 0xFFF5D4, 0xAAB0B7),
        BuildTheme("darkvale", 3, 0xF0646A, 0xF8B9BC, 0xA4A0A2),
        BuildTheme("dwarven", 4, 0x86F2E4, 0xC9F9F3, 0xA6A6A8),
        BuildTheme("goattown", 5, 0xFFD0E6, 0xFFEAF4, 0xB0A7AC),
        BuildTheme("grove", 6, 0xCDF294, 0xE8F9CF, 0xA4A8A3),
        BuildTheme("moonbay", 7, 0xFFC48A, 0xFFE4CA, 0xA4ABAF),
        BuildTheme("royal", 8, 0xFFE9A0, 0xFFF5D4, 0xA9A4AF),
        BuildTheme("slums", 9, 0xCCA880, 0xE8D8C6, 0xA8A5A2),
        BuildTheme("southshire", 10, 0xA8CCFF, 0xD8E8FF, 0xA3A7AF),
        BuildTheme("sticky", 11, 0xFFEB9C, 0xFFF6D2, 0xADA89F),
    )

    /** Outside the districts. */
    val DEFAULT = ALL[0]

    fun of(district: String?): BuildTheme = ALL.find { it.id == district } ?: DEFAULT

    /** The cards of the district screen: the left column from the top, then the right one. The first is "where I am". */
    val CARDS = listOf("here", "brickton", "brightvale", "darkvale", "dwarven", "goattown", "grove", "moonbay", "royal", "slums", "southshire", "sticky")

    /** How many pixels wide the client's letters `!` to `~` are. */
    const val WIDTHS = "1355551333515155555555555114545655555555355555555555555555353552555554551542555555535555553136"
}
