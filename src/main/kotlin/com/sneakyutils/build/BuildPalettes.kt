package com.sneakyutils.build

import org.bukkit.Location
import org.bukkit.Material

/**
 * What the districts are built of, for Build Mode's menu (`docs/build-mode.md`). SneakyPlots answers from its build
 * rules, as a service (`Bukkit.getServicesManager()`); without it the menu only knows every block there is. Main thread.
 */
interface BuildPalettes {
    /** The district at [location], or null outside every district. */
    fun districtAt(location: Location): String?

    /** The id of every district and its name for players. */
    fun districts(): Map<String, String>

    /** The blocks only [district]'s builders may place. */
    fun blocksOf(district: String): Set<Material>

    /** The blocks that can be placed in every district. */
    fun blocksEverywhere(): Set<Material>
}
