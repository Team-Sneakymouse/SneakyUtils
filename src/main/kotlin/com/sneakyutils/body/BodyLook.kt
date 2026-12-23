package com.sneakyutils.body

import com.destroystokyo.paper.profile.PlayerProfile
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.key.Key
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.MainHand
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.profile.PlayerTextures

/**
 * The item every [BodyPart] of one body shows. Call [look] (or [dress], [wear] and [hold] for a body without a player)
 * again now and then: the skin arrives a moment after the first call, and may change. Server thread only.
 */
class BodyLook(private val skins: SkinSource) {

    private val items = HashMap<BodyPart, ItemStack>()
    private var profile: PlayerProfile? = null
    /** The skin address and arm shape the limbs wear now; null: not dressed yet. */
    private var dressed: String? = null
    private var hat: ItemStack? = null

    /** Whether the hat is a mob's or player's head, which the game wears bigger: pass it to [BodyPart.place]. */
    var skull = false
        private set

    /** What [part] shows now, or null for nothing. Don't change it. */
    fun item(part: BodyPart): ItemStack? = items[part]

    /** Takes over [player]'s skin, hat and held items. */
    fun look(player: Player) {
        dress(player.playerProfile)
        val inv = player.inventory
        wear(inv.helmet)
        val right = player.mainHand == MainHand.RIGHT
        hold(if (right) inv.itemInMainHand else inv.itemInOffHand, if (right) inv.itemInOffHand else inv.itemInMainHand)
    }

    /** Puts [profile]'s skin on. Until its picture is here the limbs keep what they had; if it can't be had they're grey. */
    fun dress(profile: PlayerProfile) {
        val textures = profile.textures
        val url = textures.skin?.toString()
        val slim = textures.skinModel == PlayerTextures.SkinModel.SLIM
        if (this.profile != profile) {
            this.profile = profile
            items[BodyPart.HEAD] = ItemStack(Material.PLAYER_HEAD).apply {
                itemMeta = (itemMeta as SkullMeta).apply { playerProfile = profile }
            }
        }
        val key = "$url $slim"
        if (key == dressed) return
        val image = url?.let(skins::get)
        if (url != null && image == null) {
            if (dressed == null && skins.failed(url)) limbs(null, slim) // and still asking
            return
        }
        limbs(image, slim)
        dressed = key
    }

    private fun limbs(image: java.awt.image.BufferedImage?, slim: Boolean) {
        items[BodyPart.TORSO] = SkinPart.TORSO.item(image)
        items[BodyPart.ARM_RIGHT] = (if (slim) SkinPart.ARM_RIGHT_SLIM else SkinPart.ARM_RIGHT).item(image)
        items[BodyPart.ARM_LEFT] = (if (slim) SkinPart.ARM_LEFT_SLIM else SkinPart.ARM_LEFT).item(image)
        items[BodyPart.LEG_RIGHT] = SkinPart.LEG_RIGHT.item(image)
        items[BodyPart.LEG_LEFT] = SkinPart.LEG_LEFT.item(image)
    }

    /** Puts [worn] on the head. */
    fun wear(worn: ItemStack?) {
        if (worn == hat) return
        hat = worn?.clone()
        skull = worn != null && isSkull(worn)
        put(BodyPart.HAT, worn?.let(::onHead))
    }

    fun hold(right: ItemStack?, left: ItemStack?) {
        if (items[BodyPart.HAND_RIGHT] != right) put(BodyPart.HAND_RIGHT, right?.clone())
        if (items[BodyPart.HAND_LEFT] != left) put(BodyPart.HAND_LEFT, left?.clone())
    }

    private fun put(part: BodyPart, item: ItemStack?) {
        if (item == null || item.isEmpty) items.remove(part) else items[part] = item
    }

    companion object {
        /** The vanilla helmets the pack has a model of (`lom:mermaid_helmet_<asset>`). */
        private val HELMETS = setOf("leather", "chainmail", "iron", "gold", "diamond", "netherite", "copper", "turtle_scute")

        /** Whether [worn] is a mob's or player's head that still looks like one. */
        fun isSkull(worn: ItemStack): Boolean =
            (worn.type.name.endsWith("_HEAD") || worn.type.name.endsWith("_SKULL")) &&
                worn.getData(DataComponentTypes.ITEM_MODEL).let { it == null || it == worn.type.key() }

        /**
         * How [worn] shows on a head. The game draws an item that wears armour (its `equippable` has an asset for this
         * slot) as that armour, and anything else as the item itself, which is what our hats are. Armour of a pack's own
         * has no model to show: null.
         */
        fun onHead(worn: ItemStack): ItemStack? {
            if (worn.isEmpty) return null
            val asset = worn.getData(DataComponentTypes.EQUIPPABLE)?.takeIf { it.slot() == EquipmentSlot.HEAD }?.assetId()
                ?: return worn.clone()
            if (asset.namespace() != "minecraft" || asset.value() !in HELMETS) return null
            return ItemStack.of(Material.PAPER).apply {
                setData(DataComponentTypes.ITEM_MODEL, Key.key("lom", "mermaid_helmet_${asset.value()}"))
                worn.getData(DataComponentTypes.DYED_COLOR)?.let { setData(DataComponentTypes.DYED_COLOR, it) }
                if (worn.hasData(DataComponentTypes.ENCHANTMENTS) && worn.enchantments.isNotEmpty()) {
                    setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
                }
            }
        }
    }
}
