package com.sneakyutils.commands

import com.sneakyutils.SneakyUtils
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.attribute.Attribute
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.damage.DamageSource
import org.bukkit.damage.DamageType
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.server.ServerCommandEvent
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.event.server.TabCompleteEvent
import org.bukkit.metadata.FixedMetadataValue
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock

class HealCommandTest {

    private lateinit var server: ServerMock
    private lateinit var plugin: SneakyUtils
    private lateinit var staff: PlayerMock
    private lateinit var other: PlayerMock

    /** Stands in for CMI's own `/heal`. */
    private class CmiHeal : Command("heal") {
        var ran = 0
        override fun execute(sender: CommandSender, label: String, args: Array<out String>): Boolean {
            ran++
            return true
        }
    }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.load(SneakyUtils::class.java)
        staff = player("Staff", HealCommand.SELF, HealCommand.OTHERS)
        other = player("Other")
        server.scheduler.performTicks(2)
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    private fun player(name: String, vararg nodes: String): PlayerMock = server.addPlayer(name).also { p ->
        nodes.forEach { p.addAttachment(plugin, it, true) }
        while (p.nextMessage() != null) Unit
    }

    private fun run(sender: CommandSender, line: String) = Bukkit.dispatchCommand(sender, line)

    /** Whether a hit of [cause] gets through to [p]. */
    private fun hurts(p: PlayerMock, cause: DamageCause = DamageCause.ENTITY_ATTACK, type: DamageType = DamageType.GENERIC) =
        EntityDamageEvent(p, cause, DamageSource.builder(type).build(), 4.0).callEvent()

    @Test
    fun healsYourself() {
        staff.health = 3.0
        run(staff, "heal")
        assertEquals(20.0, staff.health)
    }

    @Test
    fun otherPluginsHealWithoutTheProtection() {
        other.health = 3.0
        other.fireTicks = 100
        other.addPotionEffect(PotionEffect(PotionEffectType.POISON, 200, 0))
        assertTrue(SneakyUtils.heal(other))
        assertEquals(20.0, other.health)
        assertEquals(0, other.fireTicks)
        assertFalse(other.hasPotionEffect(PotionEffectType.POISON))
        assertTrue(hurts(other))
    }

    @Test
    fun healingAgainKeepsTheProtectionOfTheCommand() {
        run(staff, "heal other")
        assertTrue(SneakyUtils.heal(other))
        assertFalse(hurts(other))
    }

    @Test
    fun otherPluginsCannotHealTheDead() {
        other.gameMode = GameMode.SPECTATOR
        assertFalse(SneakyUtils.heal(other))
    }

    @Test
    fun healsSomeoneElseOnly() {
        staff.health = 3.0
        other.health = 3.0
        run(staff, "heal other")
        assertEquals(20.0, other.health)
        assertEquals(3.0, staff.health)
    }

    @Test
    fun theConsoleHeals() {
        other.health = 3.0
        run(server.consoleSender, "heal Other")
        assertEquals(20.0, other.health)
    }

    @Test
    fun healsToARaisedMaximum() {
        other.getAttribute(Attribute.MAX_HEALTH)!!.baseValue = 46.0
        other.health = 3.0
        run(staff, "heal Other")
        assertEquals(46.0, other.health)
    }

    @Test
    fun harmfulEffectsGoAndGoodOnesStay() {
        val bad = listOf(PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOWNESS, PotionEffectType.BLINDNESS)
        val good = listOf(PotionEffectType.SPEED, PotionEffectType.REGENERATION, PotionEffectType.GLOWING)
        (bad + good).forEach { other.addPotionEffect(PotionEffect(it, 600, 1)) }
        run(staff, "heal Other")
        assertEquals(good.toSet(), other.activePotionEffects.map { it.type }.toSet())
    }

    @Test
    fun fireFreezingAndDrowningStop() {
        other.fireTicks = 200
        other.freezeTicks = 100
        other.remainingAir = 0
        run(staff, "heal Other")
        assertEquals(0, other.fireTicks)
        assertEquals(0, other.freezeTicks)
        assertEquals(other.maximumAir, other.remainingAir)
    }

    @Test
    fun nothingHurtsForThreeSeconds() {
        assertTrue(hurts(other))
        run(staff, "heal Other")
        assertFalse(hurts(other))
        assertTrue(hurts(staff))
        server.scheduler.performTicks(59)
        assertFalse(hurts(other))
        server.scheduler.performTicks(1)
        assertTrue(hurts(other))
    }

    @Test
    fun healingAgainRestartsTheThreeSeconds() {
        run(staff, "heal Other")
        server.scheduler.performTicks(40)
        run(staff, "heal Other")
        server.scheduler.performTicks(59)
        assertFalse(hurts(other))
        server.scheduler.performTicks(1)
        assertTrue(hurts(other))
    }

    @Test
    fun killAndTheVoidStillWork() {
        run(staff, "heal Other")
        assertTrue(hurts(other, DamageCause.KILL, DamageType.GENERIC_KILL))
        assertTrue(hurts(other, DamageCause.VOID, DamageType.OUT_OF_WORLD))
    }

    @Test
    fun nobodyIsToldOrHearsAnything() {
        other.health = 3.0
        run(staff, "heal Other")
        run(staff, "heal")
        for (p in listOf(staff, other)) {
            assertNull(p.nextMessage())
            assertNull(p.nextActionBar())
            assertNull(p.nextTitle())
            assertTrue(p.heardSounds.isEmpty())
        }
        assertNull(server.consoleSender.nextMessage())
    }

    @Test
    fun withoutPermissionNothingHappens() {
        other.health = 3.0
        run(other, "heal")
        assertEquals(3.0, other.health)
        val self = player("SelfOnly", HealCommand.SELF)
        run(self, "heal Other")
        assertEquals(3.0, other.health)
        assertNotNull(self.nextMessage())
    }

    @Test
    fun theOldCmiNodesStillCount() {
        val old = player("Old", HealCommand.CMI_SELF, HealCommand.CMI_OTHERS)
        other.health = 3.0
        run(old, "heal Other")
        assertEquals(20.0, other.health)
        val oldSelf = player("OldSelf", HealCommand.CMI_SELF)
        other.health = 3.0
        run(oldSelf, "heal Other")
        assertEquals(3.0, other.health)
    }

    @Test
    fun oursSetToFalseBeatsTheCmiNode() {
        val out = player("OptedOut", HealCommand.CMI_SELF, HealCommand.CMI_OTHERS)
        out.addAttachment(plugin, HealCommand.SELF, false)
        out.health = 3.0
        run(out, "heal")
        run(out, "heal OptedOut")
        assertEquals(3.0, out.health)
    }

    @Test
    fun theDeadStayDead() {
        other.health = 0.0
        run(staff, "heal Other")
        assertTrue(other.isDead)
        assertEquals(0.0, other.health)
    }

    @Test
    fun aRespawnSceneAndAGhostAreLeftAlone() {
        other.health = 3.0
        other.gameMode = GameMode.SPECTATOR
        run(staff, "heal Other")
        assertEquals(3.0, other.health)
        other.gameMode = GameMode.SURVIVAL
        other.setMetadata("lom_permadead", FixedMetadataValue(plugin, true))
        run(staff, "heal Other")
        assertEquals(3.0, other.health)
    }

    @Test
    fun aVanishedPlayerIsNeitherSuggestedNorFound() {
        assertEquals(listOf("Other", "Staff"), complete(staff, "/heal "))
        staff.hidePlayer(plugin, other)
        assertEquals(listOf("Staff"), complete(staff, "/heal "))
        other.health = 3.0
        run(staff, "heal Other")
        assertEquals(3.0, other.health)
        assertNotNull(staff.nextMessage())
    }

    /** What's suggested after CMI put [cmi] in at HIGHEST. */
    private fun complete(sender: CommandSender, buffer: String, cmi: List<String> = listOf("Vanished")): List<String> =
        TabCompleteEvent(sender, buffer, cmi).also { it.callEvent() }.completions

    @Test
    fun suggestionsNeedThePermissionAndLeaveOtherCommandsAlone() {
        assertEquals(emptyList<String>(), complete(other, "/heal "))
        assertEquals(listOf("Vanished"), complete(staff, "/tp "))
        assertEquals(listOf("Other"), complete(staff, "/heal o"))
    }

    /** CMI rewrites a typed `/heal` at LOW and NORMAL: by then it's ours by its full name. */
    @Test
    fun whatIsTypedGoesToOursBeforeCmiSeesIt() {
        fun typed(line: String) = PlayerCommandPreprocessEvent(staff, line).also { it.callEvent() }.message
        assertEquals("/sneakyutils:heal", typed("/heal"))
        assertEquals("/sneakyutils:heal Other", typed("/Heal Other"))
        assertEquals("/healme", typed("/healme"))
        assertEquals("/cmi heal Other", typed("/cmi heal Other"))
        val console = ServerCommandEvent(server.consoleSender, "heal Other").also { it.callEvent() }
        assertEquals("sneakyutils:heal Other", console.command)
        other.health = 3.0
        run(staff, "sneakyutils:heal Other")
        assertEquals(20.0, other.health)
    }

    @Test
    fun thePlainLabelIsOursOnceTheServerHasStarted() =
        comesBack { ServerLoadEvent(ServerLoadEvent.LoadType.STARTUP).callEvent() }

    @Test
    fun thePlainLabelIsOursAfterACmiReload() {
        comesBack { ServerCommandEvent(server.consoleSender, "cmi reload").callEvent() }
        comesBack { PlayerCommandPreprocessEvent(staff, "/cmi reload").callEvent() }
    }

    /**
     * CMI takes the label, [then] happens: it's ours again within five seconds, and CMI's own names stay. By the
     * console, which MockBukkit sends straight to the command map as `Bukkit.dispatchCommand` does.
     */
    private fun comesBack(then: () -> Unit) {
        run(server.consoleSender, "heal Other")
        val cmi = CmiHeal()
        val known = server.commandMap.knownCommands
        known["heal"] = cmi
        known["cmi:heal"] = cmi
        run(server.consoleSender, "heal Other")
        assertEquals(1, cmi.ran)
        then()
        server.scheduler.performTicks(100)
        other.health = 3.0
        run(server.consoleSender, "heal Other")
        assertEquals(1, cmi.ran)
        assertEquals(20.0, other.health)
        assertEquals(cmi, known["cmi:heal"])
        val stranger = player("Stranger")
        assertFalse(known["heal"]!!.testPermissionSilent(stranger))
        assertEquals(listOf("Other"), known["heal"]!!.tabComplete(staff, "heal", arrayOf("o")))
        stranger.disconnect()
    }
}
