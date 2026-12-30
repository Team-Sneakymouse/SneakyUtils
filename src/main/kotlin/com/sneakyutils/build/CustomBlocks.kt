package com.sneakyutils.build

import org.bukkit.Bukkit
import org.bukkit.block.Block
import java.lang.reflect.Method

/** Whether a block is one of CraftEngine's own. By name: CraftEngine is optional and starts after SneakyUtils. */
internal object CustomBlocks {
    private var isCustom: Method? = null
    private var looked = false

    fun isCustom(block: Block): Boolean {
        val method = method() ?: return false
        return try {
            method.invoke(null, block) as Boolean
        } catch (_: ReflectiveOperationException) {
            false // CraftEngine is still loading
        }
    }

    private fun method(): Method? {
        if (looked) return isCustom
        val plugin = Bukkit.getPluginManager().getPlugin("CraftEngine")?.takeIf { it.isEnabled } ?: return null
        looked = true
        isCustom = try {
            Class.forName("net.momirealms.craftengine.bukkit.api.CraftEngineBlocks", true, plugin.javaClass.classLoader)
                .getMethod("isCustomBlock", Block::class.java)
        } catch (e: ReflectiveOperationException) {
            Bukkit.getLogger().warning("Build Mode doesn't know CraftEngine's blocks: $e")
            null
        }
        return isCustom
    }
}
