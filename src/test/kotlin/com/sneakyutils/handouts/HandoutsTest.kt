package com.sneakyutils.handouts

import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito

class HandoutsTest {
    /** Room in the bag and in the inventory; everything handed out has to end up in one of the three. */
    private var bagRoom = 0
    private var pocketRoom = 0
    private var bagged = 0
    private var pocketed = 0
    private var dropped = 0

    private val bag = Handouts.Bag { _, s -> minOf(bagRoom, s.amount).also { bagRoom -= it; bagged += it } }

    /** Item stacks need a server; this one only has an amount. */
    private fun stack(n: Int): ItemStack = Mockito.mock(ItemStack::class.java).also { s ->
        var amount = n
        Mockito.`when`(s.type).thenReturn(Material.WHEAT)
        Mockito.`when`(s.amount).thenAnswer { amount }
        Mockito.doAnswer { call -> amount = call.getArgument(0); null }.`when`(s).setAmount(Mockito.anyInt())
        Mockito.`when`(s.clone()).thenAnswer { stack(amount) }
    }

    private val world = Mockito.mock(World::class.java).also { w ->
        Mockito.`when`(w.dropItem(any(Location::class.java) ?: Location(null, 0.0, 0.0, 0.0), any(ItemStack::class.java) ?: stack(1))).thenAnswer {
            dropped += it.getArgument<ItemStack>(1).amount
            null
        }
    }
    private val at = Location(world, 0.0, 0.0, 0.0)

    private val player = Mockito.mock(Player::class.java).also { p ->
        val inventory = Mockito.mock(PlayerInventory::class.java)
        Mockito.`when`(p.inventory).thenReturn(inventory)
        Mockito.`when`(p.location).thenReturn(at)
        Mockito.`when`(inventory.addItem(any(ItemStack::class.java))).thenAnswer {
            val s = it.getArgument<ItemStack>(0)
            val n = minOf(pocketRoom, s.amount)
            pocketRoom -= n
            pocketed += n
            if (n == s.amount) HashMap() else hashMapOf(0 to stack(s.amount - n))
        }
    }

    @AfterEach
    fun reset() = Handouts.bag(null)

    private fun assertWent(bag: Int, pocket: Int, ground: Int) = assertEquals(listOf(bag, pocket, ground), listOf(bagged, pocketed, dropped))

    @Test
    fun `without a bag it goes to the inventory, and what doesn't fit drops`() {
        pocketRoom = 6
        Handouts.give(player, stack(10))
        assertWent(0, 6, 4)
    }

    @Test
    fun `the bag comes first`() {
        Handouts.bag(bag)
        bagRoom = 100
        pocketRoom = 100
        Handouts.give(player, listOf(stack(10), stack(20)))
        assertWent(30, 0, 0)
    }

    @Test
    fun `a nearly full bag takes what it can, the rest goes on, nothing is lost or doubled`() {
        Handouts.bag(bag)
        bagRoom = 12
        pocketRoom = 5
        val second = stack(10)
        Handouts.give(player, listOf(stack(10), second))
        assertWent(12, 5, 3)
        assertEquals(10, second.amount)
    }

    @Test
    fun `a full bag, or one that doesn't want it, changes nothing`() {
        Handouts.bag(bag)
        pocketRoom = 100
        val s = stack(10)
        assertSame(s, Handouts.store(player, s))
        Handouts.give(player, s)
        assertWent(0, 10, 0)
    }

    @Test
    fun `store returns only the rest`() {
        Handouts.bag(bag)
        bagRoom = 13
        assertNull(Handouts.store(player, stack(10)))
        assertEquals(7, Handouts.store(player, stack(10))?.amount)
    }

    @Test
    fun `a bag that fails keeps nobody from getting their things`() {
        Handouts.bag { _, _ -> throw NoClassDefFoundError("gone") }
        pocketRoom = 100
        Handouts.give(player, stack(10))
        assertWent(0, 10, 0)
    }
}
