package com.sneakyutils.util

import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.SoundCategory
import org.bukkit.entity.Player

/**
 * Vanish-safe output: never let ordinary players notice a vanished staff member through a plugin.
 *
 * CMI's /vanish hides the player with [Player.hidePlayer] from everyone without see-vanish, so the per-viewer test is
 * simply `viewer.canSee(target)`: staff who can see vanished players keep seeing them, everyone else doesn't. Use
 * these helpers wherever a plugin shows players to other players (lists, counts, picks, tab completion), tells others
 * about a player (broadcasts, notices), or plays a sound or particle *because of* a player (passives, trails,
 * abilities, footsteps). Mechanics with no viewer (mobs targeting, area abilities, quorum counts) use
 * [PlayerUtil.canTarget] or [PlayerUtil.isVanished].
 *
 * Anything riding a vanished player (displays, nametags, models) is hidden from viewers who can't see them by
 * SneakyUtils itself ([VanishRiders]); plugins don't need to do that.
 *
 * Server thread. Java-callable (no Kotlin function types).
 */
object Vanish {

    /** Whether viewer may see target. Always true for oneself; with no viewer (console, a mechanic), true unless target is vanished. */
    @JvmStatic
    fun canSee(viewer: Player?, target: Player): Boolean {
        if (viewer == null) return !PlayerUtil.isVanished(target)
        return viewer == target || viewer.canSee(target)
    }

    /** Whether target is hidden from at least ordinary players (vanished): what to check before something public about them. */
    @JvmStatic
    fun isVanished(target: Player): Boolean = PlayerUtil.isVanished(target)

    /** Online players viewer can see (viewer included). For lists, menus, contact pickers and tab completion. */
    @JvmStatic
    fun visiblePlayers(viewer: Player?): List<Player> = Bukkit.getOnlinePlayers().filter { canSee(viewer, it) }

    /** Names of [visiblePlayers] that start with prefix (case-insensitive): drop-in for player-name tab completion. */
    @JvmStatic
    fun completeNames(viewer: Player?, prefix: String): List<String> =
        visiblePlayers(viewer).map { it.name }.filter { it.startsWith(prefix, ignoreCase = true) }

    /** How many online players viewer can see. Without a viewer, everyone who isn't vanished. */
    @JvmStatic
    fun visibleCount(viewer: Player?): Int = Bukkit.getOnlinePlayers().count { canSee(viewer, it) }

    /**
     * Players in at's world within radius blocks of at who can see source: the audience for a sound, particle or
     * message caused by source. radius <= 0 means the whole world. source themself is included when in range.
     */
    @JvmStatic
    fun audience(source: Player, at: Location, radius: Double): List<Player> {
        val world = at.world ?: return emptyList()
        val r2 = radius * radius
        return world.players.filter {
            (radius <= 0 || it.location.distanceSquared(at) <= r2) && (it == source || it.canSee(source))
        }
    }

    /** Plays a sound at at caused by source: to everyone nearby normally, only to viewers who can see source while vanished. */
    @JvmStatic
    fun playSound(source: Player, at: Location, sound: Sound, category: SoundCategory, volume: Float, pitch: Float) {
        if (!isVanished(source)) {
            at.world?.playSound(at, sound, category, volume, pitch)
            return
        }
        for (p in audience(source, at, hearingRange(volume))) p.playSound(at, sound, category, volume, pitch)
    }

    /** [playSound] for a sound key (custom pack sounds such as `lom:...`). */
    @JvmStatic
    fun playSound(source: Player, at: Location, sound: String, category: SoundCategory, volume: Float, pitch: Float) {
        if (!isVanished(source)) {
            at.world?.playSound(at, sound, category, volume, pitch)
            return
        }
        for (p in audience(source, at, hearingRange(volume))) p.playSound(at, sound, category, volume, pitch)
    }

    /** Spawns a particle at at caused by source; while source is vanished only viewers who can see them get it. */
    @JvmStatic
    @JvmOverloads
    fun <T> spawnParticle(
        source: Player,
        particle: Particle,
        at: Location,
        count: Int,
        dx: Double = 0.0,
        dy: Double = 0.0,
        dz: Double = 0.0,
        speed: Double = 0.0,
        data: T? = null,
        force: Boolean = false,
    ) {
        if (!isVanished(source)) {
            at.world?.spawnParticle(particle, at, count, dx, dy, dz, speed, data, force)
            return
        }
        val range = if (force) 512.0 else 32.0
        for (p in audience(source, at, range)) p.spawnParticle(particle, at, count, dx, dy, dz, speed, data, force)
    }

    /** Sends message to every online player who can see subject (and the console): for notices about subject. */
    @JvmStatic
    fun broadcastAbout(subject: Player, message: Component) {
        for (p in Bukkit.getOnlinePlayers()) if (p == subject || p.canSee(subject)) p.sendMessage(message)
        Bukkit.getConsoleSender().sendMessage(message)
    }

    /** Vanilla hearing range of a sound at volume (16 blocks per 1.0, at least 16). */
    private fun hearingRange(volume: Float): Double = 16.0 * maxOf(1f, volume)
}
