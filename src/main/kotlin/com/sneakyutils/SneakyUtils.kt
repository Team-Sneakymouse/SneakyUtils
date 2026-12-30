package com.sneakyutils

import com.sneakyutils.boards.Boards
import com.sneakyutils.commands.ReplacedCommands
import com.sneakyutils.integration.Probe
import com.sneakyutils.items.SilentSounds
import com.sneakyutils.network.NetworkKicks
import com.sneakyutils.paystubs.PaystubDays
import com.sneakyutils.secrets.SecretService
import com.sneakyutils.secrets.Secrets
import com.sneakyutils.secrets.SecretsCommand
import com.sneakyutils.signals.Blasts
import com.sneakyutils.targets.VirtualTargets
import com.sneakyutils.targets.VirtualTargetsListener
import com.sneakyutils.tracking.TrackedThings
import com.sneakyutils.body.PlayerSkins
import com.sneakyutils.triggers.Triggers
import com.sneakyutils.triggers.service.TriggersCommand
import com.sneakyutils.triggers.service.TriggerService
import com.sneakyutils.util.AlteredBlockListener
import com.sneakyutils.util.AlteredBlockManager
import com.sneakyutils.util.FarPlayers
import com.sneakyutils.util.PlayerCheckCache
import com.sneakyutils.util.PlayerConcealment
import com.sneakyutils.util.SoundUtil
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/**
 * Public functions in com.sneakyutils.* are a published API every Sneaky plugin compiles against: add overloads,
 * don't rename, remove or change semantics (search repository source trees for usages first).
 */
open class SneakyUtils : JavaPlugin() {

    /** SneakyDiagnostics measurements (optional; does nothing without SneakyDiagnostics). */
    private val probe = Probe(this, "sneakyutils-ticks-2")

    companion object {
        const val IDENTIFIER = "sneakyutils"
        // Frozen with the altered_block_* PDC keys (AlteredBlockManager): add new keys and migrate on load.
        const val ALTERED_BLOCK_TAG = "sneakyutils_altered_block"

        lateinit var instance: SneakyUtils
            private set

        private var alteredBlockManager: AlteredBlockManager? = null

        @JvmStatic
        fun getAlteredBlockManager(): AlteredBlockManager =
            alteredBlockManager
                ?: error("SneakyUtils is not enabled; AlteredBlockManager is unavailable")

        private var playerConcealment: PlayerConcealment? = null

        /** Concealed players ([com.sneakyutils.util.PlayerUtil.conceal]); null while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getPlayerConcealment(): PlayerConcealment? = playerConcealment

        internal var farPlayers: FarPlayers? = null
            private set

        private var playerSkins: PlayerSkins? = null

        /** Pictures of players' skins, for bodies drawn as items (`docs/body.md`). Throws while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getPlayerSkins(): PlayerSkins =
            playerSkins ?: error("SneakyUtils is not enabled; PlayerSkins is unavailable")

        private var triggers: TriggerService? = null

        /** The shared trigger service ([Triggers], `docs/triggers.md`). Throws while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getTriggers(): Triggers =
            triggers ?: error("SneakyUtils is not enabled; Triggers is unavailable")

        /** The shared trigger service, or null while SneakyUtils isn't enabled. */
        @JvmStatic
        fun triggersOrNull(): Triggers? = triggers

        private var secretService: SecretService? = null

        /** Secrets from Infisical with environment fallback ([Secrets], `docs/secrets.md`). Throws while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getSecrets(): Secrets =
            secretService?.secrets ?: error("SneakyUtils is not enabled; Secrets is unavailable")

        /** Secrets, or null while SneakyUtils isn't enabled. */
        @JvmStatic
        fun secretsOrNull(): Secrets? = secretService?.secrets

        private var trackedThings: TrackedThings? = null

        /** What the Dashboard's map follows ([TrackedThings], `docs/tracking.md`). Throws while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getTrackedThings(): TrackedThings =
            trackedThings ?: error("SneakyUtils is not enabled; TrackedThings is unavailable")

        /** What the Dashboard's map follows, or null while SneakyUtils isn't enabled. */
        @JvmStatic
        fun trackedThingsOrNull(): TrackedThings? = trackedThings

        private var boards: Boards? = null

        /** The score boards of the Dashboard's Shows page ([Boards], `docs/boards.md`). Throws while SneakyUtils isn't enabled. */
        @JvmStatic
        fun getBoards(): Boards = boards ?: error("SneakyUtils is not enabled; Boards is unavailable")

        /** The score boards, or null while SneakyUtils isn't enabled. */
        @JvmStatic
        fun boardsOrNull(): Boards? = boards

        /**
         * Heals [player] as `/heal` does, but without its 3 seconds of protection: full health, and everything harmful gone
         * (`docs/replaced-commands.md`). False, and nothing done, when they are dead. Main thread.
         */
        @JvmStatic
        fun heal(player: Player): Boolean = instance.replacedCommands.healing.heal(player, protect = false)

        /**
         * Whether [player] is in Build Mode, our creative (`docs/build-mode.md`): their game mode is survival, but what they
         * break and place is staff building, not play. For whatever rewards or limits breaking and placing. Main thread.
         */
        @JvmStatic
        fun isBuilding(player: Player): Boolean = instance.replacedCommands.buildMode.isOn(player)

        fun log(message: String) {
            instance.logger.info(message)
        }
    }

    /** One paystub a day ([com.sneakyutils.paystubs.Paystubs], `docs/paystubs.md`). */
    private var paystubDays: PaystubDays? = null

    /** Kicks on dev disconnect from the whole network (`docs/network-kick.md`). */
    private var networkKicks: NetworkKicks? = null

    /** CMI commands with our own version (`docs/replaced-commands.md`). */
    private val replacedCommands by lazy { ReplacedCommands(this) }

    override fun onLoad() {
        instance = this
        if (SoundUtil.resolve("minecraft:intentionally_empty") == null) SilentSounds.install(logger) // 26.4
        // Registered once, here: Paper refuses lifecycle handlers after the first enable. The command reads the
        // running service on each use and answers "not running" while SneakyUtils is off.
        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(TriggersCommand { triggers }.create(), "Trigger service stats and profiling")
            event.registrar().register(SecretsCommand { secretService }.create(), "Infisical secrets status and refresh")
            replacedCommands.register(event.registrar())
        }
    }

    /** Set by the first enable. Paper closes a plugin's jar when it is disabled, so this instance can't run again. */
    private var enabledOnce = false

    override fun onEnable() {
        if (enabledOnce) {
            // Enabled again after a disable (plugman): classes not loaded yet can't be read from the closed jar, and
            // Paper puts the closed class loader back in the lookup chain other plugins use, so the next /ms reload
            // fails for everyone. Stay off instead; disabling again takes the class loader back out.
            logger.severe(
                "SneakyUtils can't be enabled again after a disable (Paper closed its jar); it stays off. " +
                    "Restart the server to turn it back on.",
            )
            server.pluginManager.disablePlugin(this)
            return
        }
        enabledOnce = true
        alteredBlockManager = AlteredBlockManager(this)
        server.pluginManager.registerEvents(AlteredBlockListener(), this)
        Blasts(this).let {
            alteredBlockManager?.blasts = it
            server.pluginManager.registerEvents(it, this)
        }
        // Chunks loaded before this plugin enabled (spawn chunks) fired no ChunkLoadEvent for it.
        alteredBlockManager?.restoreLoadedChunks()
        playerConcealment = PlayerConcealment(this).also { it.start() }
        farPlayers = FarPlayers(this).also { it.start() }
        playerSkins = PlayerSkins(this)
        saveDefaultConfig()
        PlayerCheckCache.active = PlayerCheckCache(this).also {
            it.configure(config)
            it.start()
        }
        triggers = TriggerService(this, probe).also { it.start() }
        trackedThings = TrackedThings(this).also { it.start() }
        boards = Boards(this).also { it.start() }
        secretService = SecretService(this).also { it.start() }
        paystubDays = PaystubDays(this).also { it.start() }
        networkKicks = NetworkKicks(this).also { it.start() }
        server.pluginManager.registerEvents(VirtualTargetsListener(), this)
        replacedCommands.start()
        probe.hook()
        logger.info("SneakyUtils enabled.")
    }

    override fun onDisable() {
        probe.unhook()
        if (enabledOnce) replacedCommands.shutdown()
        networkKicks?.shutdown()
        networkKicks = null
        paystubDays?.shutdown()
        paystubDays = null
        secretService?.shutdown()
        secretService = null
        boards?.shutdown()
        boards = null
        trackedThings?.shutdown()
        trackedThings = null
        triggers?.shutdown()
        triggers = null
        VirtualTargets.clear()
        PlayerCheckCache.active?.shutdown()
        PlayerCheckCache.active = null
        playerSkins?.shutdown()
        playerSkins = null
        farPlayers?.shutdown()
        farPlayers = null
        playerConcealment?.shutdown()
        playerConcealment = null
        alteredBlockManager?.restoreAll()
        alteredBlockManager = null
        logger.info("SneakyUtils disabled.")
    }
}
