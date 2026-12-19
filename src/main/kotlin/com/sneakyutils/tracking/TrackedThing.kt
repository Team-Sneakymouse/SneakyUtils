package com.sneakyutils.tracking

import java.util.UUID

/**
 * Something the admins follow on the Dashboard's map: a vehicle, a unique item, an NPC. A source
 * ([TrackedThingSource]) describes each of its things as it is right now; it doesn't change after it is built.
 *
 * Where it is comes in one of three forms, most specific first:
 * - [holder]: it is with that player (held, worn, driven). The map draws it on the player's marker, so it moves with
 *   them. [place] is still set to where the source last knew it to be, the fallback while that player isn't on the map.
 * - [attachedTo]: it moves with another tracked thing (a towed vehicle), given as `kind:id`.
 * - [place] alone: it is there. Null when it has no position (in a garage, gone).
 *
 * ```java
 * TrackedThing.builder("vehicle", "vehicle", id.toString())
 *     .type("palacopter").label("Kael's Palacopter").state("driven")
 *     .holder(driver.getUniqueId()).place(root.getLocation()).owner(owner).since(drivenAt)
 *     .build();
 * ```
 *
 * Usage and rules for plugin authors: `docs/tracking.md`.
 *
 * @property category What the map groups and toggles it by: `vehicle`, `legendary`, `npc`. Lower case.
 * @property kind Its kind as a [com.sneakyutils.signals.ChronicleEvent] thing (`vehicle`, `orb`, `item`, `npc`), so the
 * Dashboard can link it to its history. Lower case.
 * @property id Its id within [kind], the same id its chronicle events use. Stable for as long as the thing exists.
 * @property type What sort of thing it is, for the map's icon: a vehicle type id, a magic item id. Null when the
 * category says enough.
 * @property label What the map shows: a plain-text name.
 * @property state One lower-case word: `parked`, `driven`, `held`, `ground`, `placed`, `spawned`, `gone`, ...
 * @property holder Account of the player it is with, or null.
 * @property attachedTo `kind:id` of the tracked thing it moves with, or null.
 * @property place Where it is, or where it was last known to be; null when it has no position.
 * @property owner Account that owns it, or null.
 * @property riders Accounts of the players aboard other than [holder] (a vehicle's passengers).
 * @property since When it entered [state], in epoch milliseconds, or null when unknown.
 * @property skin The hash at the end of a skin's `textures.minecraft.net/texture/<hash>` URL, for something that looks
 * like a player (an NPC): the map draws that face instead of the category icon. Null for anything else.
 * @property character The SneakyCharacterManager character it is (a character left behind as an NPC), or null; the
 * Dashboard links it to that character's page.
 */
data class TrackedThing(
    val category: String,
    val kind: String,
    val id: String,
    val type: String?,
    val label: String,
    val state: String,
    val holder: UUID?,
    val attachedTo: String?,
    val place: TrackedPlace?,
    val owner: UUID?,
    val riders: List<UUID>,
    val since: Long?,
    val skin: String?,
    val character: UUID?,
) {
    /** Without a skin: the constructor before [skin] existed, kept so plugins built against it still run. */
    constructor(
        category: String, kind: String, id: String, type: String?, label: String, state: String, holder: UUID?,
        attachedTo: String?, place: TrackedPlace?, owner: UUID?, riders: List<UUID>, since: Long?,
    ) : this(category, kind, id, type, label, state, holder, attachedTo, place, owner, riders, since, null, null)

    /** Without a character: the constructor before [character] existed, kept so plugins built against it still run. */
    constructor(
        category: String, kind: String, id: String, type: String?, label: String, state: String, holder: UUID?,
        attachedTo: String?, place: TrackedPlace?, owner: UUID?, riders: List<UUID>, since: Long?, skin: String?,
    ) : this(category, kind, id, type, label, state, holder, attachedTo, place, owner, riders, since, skin, null)

    init {
        require(WORD.matches(category)) { "category must be lower case [a-z0-9_], 1 to 32 characters: $category" }
        require(WORD.matches(kind)) { "kind must be lower case [a-z0-9_], 1 to 32 characters: $kind" }
        require(ID.matches(id)) { "id must be 1 to 64 characters of [A-Za-z0-9_.:-]: $id" }
        require(WORD.matches(state)) { "state must be lower case [a-z0-9_], 1 to 32 characters: $state" }
        require(label.isNotBlank()) { "label must not be blank" }
        require(attachedTo == null || ID.matches(attachedTo.substringAfter(':')) && attachedTo.contains(':')) {
            "attachedTo must be kind:id: $attachedTo"
        }
        require(skin == null || SKIN.matches(skin)) { "skin must be a texture hash, 1 to 128 hex digits: $skin" }
    }

    /** `kind:id`, the form the Dashboard and chronicle events name it by. */
    val key: String get() = "$kind:$id"

    /** Collects a [TrackedThing]; [build] checks it. Every setter returns this builder. */
    class Builder internal constructor(
        private val category: String,
        private val kind: String,
        private val id: String,
    ) {
        private var type: String? = null
        private var label: String? = null
        private var state: String = "present"
        private var holder: UUID? = null
        private var attachedTo: String? = null
        private var place: TrackedPlace? = null
        private var owner: UUID? = null
        private var riders: List<UUID> = emptyList()
        private var since: Long? = null
        private var skin: String? = null
        private var character: UUID? = null

        fun type(type: String?): Builder = apply { this.type = type }

        /** Defaults to [id]. */
        fun label(label: String?): Builder = apply { this.label = label }

        /** Defaults to `present`. */
        fun state(state: String): Builder = apply { this.state = state }

        fun holder(account: UUID?): Builder = apply { holder = account }

        /** The tracked thing it moves with, by kind and id. */
        fun attachedTo(kind: String?, id: String?): Builder =
            apply { attachedTo = if (kind == null || id == null) null else "$kind:$id" }

        fun place(place: TrackedPlace?): Builder = apply { this.place = place }

        /** Where a location is; null (or a location without a world) means no position. */
        fun place(location: org.bukkit.Location?): Builder = apply { place = TrackedPlace.of(location) }

        fun owner(account: UUID?): Builder = apply { owner = account }

        fun riders(accounts: Collection<UUID>?): Builder =
            apply { riders = accounts?.let { java.util.List.copyOf(it) } ?: emptyList() }

        /** Epoch milliseconds. */
        fun since(epochMillis: Long?): Builder = apply { since = epochMillis }

        /** The skin's texture hash; Paper's `PlayerProfile.textures.skin` URL gives it as its last path segment. */
        fun skin(hash: String?): Builder = apply { skin = hash }

        /** The SneakyCharacterManager character id. */
        fun character(id: UUID?): Builder = apply { character = id }

        /** @throws IllegalArgumentException when a value breaks the rules on [TrackedThing]'s properties. */
        fun build(): TrackedThing =
            TrackedThing(category, kind, id, type, label ?: id, state, holder, attachedTo, place, owner, riders, since, skin, character)
    }

    companion object {
        private val WORD = Regex("[a-z0-9_]{1,32}")
        private val ID = Regex("[A-Za-z0-9_.:-]{1,64}")
        private val SKIN = Regex("[0-9a-fA-F]{1,128}")

        @JvmStatic
        fun builder(category: String, kind: String, id: String): Builder = Builder(category, kind, id)
    }
}

/** A position in the world named [world] (the Bukkit world name). */
data class TrackedPlace(val world: String, val x: Double, val y: Double, val z: Double) {
    companion object {
        /** The location's world and coordinates, or null without a location or a loaded world. */
        @JvmStatic
        fun of(location: org.bukkit.Location?): TrackedPlace? {
            val world = location?.world ?: return null
            return TrackedPlace(world.name, location.x, location.y, location.z)
        }
    }
}

/**
 * Describes one plugin's tracked things as they are now. Called on the server thread about once a second and soon
 * after [TrackedThings.changed], so it must be cheap: read what the plugin keeps in memory, never the disk or the
 * database, and don't load chunks.
 */
fun interface TrackedThingSource {
    fun things(): Collection<TrackedThing>
}
