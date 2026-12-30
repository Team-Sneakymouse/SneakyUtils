package com.sneakyutils.items

import ca.spottedleaf.converter.datatypes.DataHook
import ca.spottedleaf.converter.types.ListType
import ca.spottedleaf.converter.types.MapType
import ca.spottedleaf.converter.types.TypeUtil
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Items saved before 26.4 may name the sound minecraft:intentionally_empty, which 26.4 no longer has registered. Paper's conversion of old
 * items leaves the name in, and `ItemStack.deserializeBytes` then throws, so whatever a plugin kept that way would be lost. This adds the
 * missing step to Paper's own conversion, for items stored anywhere: by plugins, in chests, on players.
 *
 * The sound is then given by its id, as a resource pack's own is, and games play nothing for it. Leaving it out won't do: Minecraft's own step
 * comes later and gives components without a sound the eating or armor one. New items get the same form (SneakyItems and the plugins'
 * ComponentSounds), so that they stack with old ones.
 *
 * Names Paper's converter library, so only load it on 26.4 ([install] is called there). It can go once Paper does this itself or no item saved
 * before 26.4 is left.
 */
internal object SilentSounds {
    private const val SILENT = "minecraft:intentionally_empty"

    /** The components that name sounds, some deep inside (a consumable's effects). */
    private val COMPONENTS = listOf(
        "consumable", "death_protection", "equippable", "blocks_attacks", "kinetic_weapon", "piercing_weapon", "instrument", "break_sound",
    ).map { "minecraft:$it" }

    /** Before the worlds load. A failure is logged: such items then can't be read. */
    fun install(log: Logger) {
        try {
            val types = Class.forName("ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry")
            val components = types.getField("DATA_COMPONENTS").get(null)
            components.javaClass.getMethod("addStructureHook", Int::class.javaPrimitiveType, DataHook::class.java).invoke(components, 1, Hook)
        } catch (e: Exception) {
            log.log(Level.SEVERE, "Items saved with the silent sound before 26.4 can't be read: Paper's item conversion has changed", e)
        }
    }

    private object Hook : DataHook<MapType, MapType>() {
        override fun preHook(components: MapType, from: Long, to: Long): MapType? {
            byId(components)
            return null
        }

        override fun postHook(components: MapType, from: Long, to: Long): MapType? = null
    }

    /** Gives the silent sound in an item's [components] by its id. */
    internal fun byId(components: MapType) {
        for (name in COMPONENTS) fix(components, name)
    }

    private fun fix(map: MapType, key: String) {
        if (key == "sound_id") return // done already: Paper calls the hook before each of its steps
        when (val value = map.getGeneric(key)) {
            SILENT -> map.setMap(key, silent(map.typeUtil))
            else -> inside(value)
        }
    }

    private fun inside(value: Any?) {
        when (value) {
            is MapType -> for (key in value.keys().toList()) fix(value, key)
            is ListType -> for (i in 0 until value.size()) {
                val item = value.getGeneric(i)
                if (item == SILENT) value.setMap(i, silent(value.typeUtil)) else inside(item)
            }
        }
    }

    private fun silent(types: TypeUtil<*>): MapType = types.createEmptyMap().apply { setString("sound_id", SILENT) }
}
