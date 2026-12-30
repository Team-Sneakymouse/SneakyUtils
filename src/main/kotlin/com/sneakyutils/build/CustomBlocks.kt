package com.sneakyutils.build

import org.bukkit.Bukkit
import org.bukkit.block.Block
import org.bukkit.block.BlockState
import org.bukkit.block.data.BlockData
import java.lang.reflect.Method

/**
 * Whether a block is one of CraftEngine's own. Looked up by name: an import would put CraftEngine's artifact on the build of
 * the plugin every other one is built on, for this one question. Without the class or method the answer is always no, with
 * a warning in the log: its blocks then break like any other.
 */
internal object CustomBlocks {
    private var customState: Method? = null
    private var looked = false

    fun isCustom(block: Block): Boolean = isCustom(block.blockData)

    fun isCustom(state: BlockState): Boolean = isCustom(state.blockData)

    private fun isCustom(data: BlockData): Boolean {
        val method = method() ?: return false
        return try {
            method.invoke(null, data) != null
        } catch (_: ReflectiveOperationException) {
            false // CraftEngine is still loading
        }
    }

    private fun method(): Method? {
        if (looked) return customState
        val plugin = Bukkit.getPluginManager().getPlugin("CraftEngine")?.takeIf { it.isEnabled } ?: return null
        looked = true
        customState = try {
            Class.forName("net.momirealms.craftengine.bukkit.api.CraftEngineBlocks", true, plugin.javaClass.classLoader)
                .getMethod("getCustomBlockState", BlockData::class.java)
        } catch (e: ReflectiveOperationException) {
            Bukkit.getLogger().warning("Build Mode doesn't know CraftEngine's blocks: $e")
            null
        }
        return customState
    }
}
