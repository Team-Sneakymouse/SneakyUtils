package com.sneakyutils.commands

import org.bukkit.GameMode
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import org.bukkit.potion.PotionEffectType
import java.util.UUID
import java.util.logging.Level

/**
 * What `/heal` does (Rob, 2026-12-28): full health, everything harmful gone, and no damage for [IMMUNE_TICKS]. Other plugins
 * heal the same way, without the protection: [SneakyUtils.heal][com.sneakyutils.SneakyUtils.Companion.heal].
 */
internal class Healing(private val plugin: Plugin) : Listener {
    /** The server tick each healed player can be hurt again. */
    private val immuneUntil = HashMap<UUID, Int>()

    fun start() = plugin.server.pluginManager.registerEvents(this, plugin)

    /** Heals [player] and keeps damage off them for a while if [protect]. False, and nothing done, for the dead: a heal never revives. */
    fun heal(player: Player, protect: Boolean): Boolean {
        if (dead(player)) return false
        for (effect in player.activePotionEffects) {
            if (effect.type.effectCategory == PotionEffectType.Category.HARMFUL) player.removePotionEffect(effect.type)
        }
        player.fireTicks = 0
        player.freezeTicks = 0
        player.remainingAir = player.maximumAir
        reach("MagicSpells") { clearSpells(it, player) }
        fill(player)
        if (protect) immuneUntil[player.uniqueId] = plugin.server.currentTick + IMMUNE_TICKS
        return true
    }

    /** Dead, watching their own death (SneakyHoldover's respawn is a spectator), or a ghost waiting for the Clerics. */
    private fun dead(player: Player) =
        player.isDead || player.health <= 0 || player.gameMode == GameMode.SPECTATOR || player.hasMetadata(PERMADEAD)

    private fun fill(player: Player) {
        player.health = player.getAttribute(Attribute.MAX_HEALTH)?.value ?: return
        // SneakyRacials keeps the real health (240 of 300) and shows it as ten hearts. It takes full hearts in on its
        // own, but not right after a hit, so it's told.
        reach("SneakyRacials") {
            val api = it.loadClass("com.sneakymouse.sneakyracials.SneakyRacialsApi")
            val max = api.getMethod("maxHealth", Player::class.java).invoke(null, player)
            api.getMethod("setHealth", Player::class.java, Double::class.javaPrimitiveType).invoke(null, player, max)
        }
    }

    /** Ends MagicSpells' damage over time, stuns and silences on [player]. */
    private fun clearSpells(loader: ClassLoader, player: Player) {
        val spells = loader.loadClass("com.nisovin.magicspells.MagicSpells").getMethod("getSpellsOrdered").invoke(null) as List<*>
        for ((type, method, takes) in SPELLS) {
            val spellClass = loader.loadClass("com.nisovin.magicspells.spells.targeted.$type")
            val end = spellClass.getMethod(method, takes)
            for (spell in spells) if (spellClass.isInstance(spell)) end.invoke(spell, player)
        }
    }

    /** Runs [call] with the class loader of plugin [name] if it's on. Reflection: they load after SneakyUtils. */
    private fun reach(name: String, call: (ClassLoader) -> Unit) {
        val other = plugin.server.pluginManager.getPlugin(name)?.takeIf { it.isEnabled } ?: return
        try {
            call(other.javaClass.classLoader)
        } catch (e: ReflectiveOperationException) {
            plugin.logger.log(Level.WARNING, "A heal couldn't reach $name", e)
        }
    }

    /** LOWEST: before SneakyRacials turns the damage into real health, and before anything reacts to the hit. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDamage(event: EntityDamageEvent) {
        if (immuneUntil.isEmpty()) return
        val until = immuneUntil[event.entity.uniqueId] ?: return
        if (plugin.server.currentTick >= until) immuneUntil.remove(event.entity.uniqueId)
        else if (event.cause !in ALWAYS_HURTS) event.isCancelled = true
    }

    @EventHandler
    fun onDeath(event: PlayerDeathEvent) {
        immuneUntil.remove(event.entity.uniqueId)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        immuneUntil.remove(event.player.uniqueId)
    }

    companion object {
        /** 3 seconds. */
        const val IMMUNE_TICKS = 60

        /** `/kill` and falling out of the world still work on someone just healed. */
        private val ALWAYS_HURTS = setOf(DamageCause.KILL, DamageCause.SUICIDE, DamageCause.VOID)

        /** Player metadata from a permadeath until the character lives again (SneakyMobile's Clerics). */
        private const val PERMADEAD = "lom_permadead"

        private val SPELLS = listOf(
            Triple("DotSpell", "cancelDot", LivingEntity::class.java),
            Triple("StunSpell", "removeStun", Entity::class.java),
            Triple("SilenceSpell", "removeSilence", Entity::class.java),
        )
    }
}
