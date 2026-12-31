package com.sneakyutils.paystubs

import com.sneakyutils.util.PlayerUtil
import com.sneakyutils.util.io.AtomicFiles
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/**
 * One paystub a day (Rob, 2026-12-27): a player is handed at most one paystub per job per day, casino slips included.
 * The one place every plugin asks before it hands one out:
 * ```kotlin
 * if (carriesNone(player)) Paystubs.handOut(player, "surfing") { give(player) }
 * ```
 * The limit is the account's (the player UUID), so another character gets no second one. The pay itself stays in the
 * plugin's own account of the character, whatever is answered here: what is earned after the day's stub waits there and
 * is on the next one. Who was refused is kept, and is offered to the job's [due] handler once a new day has begun.
 *
 * The day starts at midnight in the server's time zone ([today]). Kept over a restart in `paystubs.txt`.
 * Server thread. See `docs/paystubs.md`.
 */
object Paystubs {
    /** What "now" is; a test sets it to move the day. */
    @JvmStatic
    var clock: Clock = Clock.systemDefaultZone()

    private data class Holder(val id: String, val job: String)

    private class Due(val owner: Plugin, val handler: Consumer<Player>)

    /** Account and job -> the day its last paystub was handed out. */
    private val given = HashMap<Holder, LocalDate>()

    /** Character and job of everyone who was refused and hasn't had a paystub since. */
    private val owed = LinkedHashSet<Holder>()
    private val due = LinkedHashMap<String, Due>()
    private var file: Path? = null
    private var log: (String) -> Unit = {}

    /** Told when somebody new waits for the next day's paystub. */
    internal var waits: () -> Unit = {}

    /** The paystub day: the date in the server's time zone. */
    @JvmStatic
    fun today(): LocalDate = LocalDate.now(clock)

    /** When [today] began: what daily cash limits count from. */
    @JvmStatic
    fun dayStart(): Instant = today().atStartOfDay(clock.zone).toInstant()

    /** How long until the next paystub day. */
    @JvmStatic
    fun untilTomorrow(): Duration = Duration.between(clock.instant(), today().plusDays(1).atStartOfDay(clock.zone).toInstant())

    /**
     * Hands [player] today's paystub for [job] through [give], unless their account already had one today. [give] hands
     * the item over and answers whether it did; only then does it count. True when a paystub was handed out. When the
     * account had its paystub, the character is offered to the job's [due] handler from tomorrow.
     */
    @JvmStatic
    fun handOut(player: Player, job: String, give: BooleanSupplier): Boolean {
        val account = Holder(player.uniqueId.toString(), checked(job))
        val character = Holder(worn(player), job)
        if (given[account] == today()) {
            if (owed.add(character)) {
                save()
                waits()
            }
            return false
        }
        if (!give.asBoolean) return false
        given[account] = today()
        owed -= character
        save()
        return true
    }

    /** Whether [player]'s account can still be handed a paystub for [job] today. */
    @JvmStatic
    fun ready(player: Player, job: String): Boolean = given[Holder(player.uniqueId.toString(), checked(job))] != today()

    /**
     * Has [handler] called for a player whose character waits for a [job] paystub, once their account can have one: when
     * a day begins, and a few seconds after a join or character load. The handler does what a payment does: if the
     * account holds something and they carry no paystub, it calls [handOut]. One handler a job, gone with its plugin.
     */
    @JvmStatic
    fun due(owner: Plugin, job: String, handler: Consumer<Player>) {
        due[checked(job)] = Due(owner, handler)
    }

    /** Whether anybody waits for a paystub. */
    internal fun anyWaiting(): Boolean = owed.isNotEmpty()

    /** Offers [player] every paystub their character waits for and their account can have today. */
    internal fun offer(player: Player) {
        val character = worn(player)
        for ((job, d) in due.toList()) {
            if (!d.owner.isEnabled || Holder(character, job) !in owed || !ready(player, job)) continue
            try {
                d.handler.accept(player)
            } catch (e: RuntimeException) {
                log("The $job paystub of ${player.name} couldn't be handed out: $e")
            }
        }
    }

    private fun worn(player: Player): String = PlayerUtil.characterId(player) ?: player.uniqueId.toString()

    private fun checked(job: String): String = job.also { require(it.isNotEmpty() && it.none(Char::isWhitespace)) { "a job is one word: '$it'" } }

    /** Reads [from] and keeps it up to date from now on. */
    internal fun open(from: Path, log: (String) -> Unit) {
        file = from
        this.log = log
        given.clear()
        owed.clear()
        if (!Files.exists(from)) return
        try {
            for (line in Files.readAllLines(from)) read(line.split(' '))
        } catch (e: IOException) {
            log("Couldn't read $from: $e")
        }
    }

    private fun read(words: List<String>) {
        when {
            words.size == 4 && words[0] == "given" -> runCatching { given[Holder(UUID.fromString(words[1]).toString(), words[2])] = LocalDate.parse(words[3]) }
            words.size == 3 && words[0] == "owed" -> owed += Holder(words[1], words[2])
        }
    }

    internal fun close() {
        file = null
        waits = {}
        given.clear()
        owed.clear()
        due.clear()
    }

    private var holding = false
    private var unsaved = false

    /** Runs [work] and writes the file once after it, however many paystubs it handed out (midnight, for everyone online). */
    internal fun savingOnce(work: () -> Unit) {
        if (holding) return work()
        holding = true
        try {
            work()
        } finally {
            holding = false
            if (unsaved) save()
        }
    }

    /** Written at once: it changes at most once a day per player and job. Days gone by are left out. */
    private fun save() {
        unsaved = holding
        if (holding) return
        val to = file ?: return
        val today = today()
        given.values.removeIf { it != today }
        try {
            Files.createDirectories(to.parent)
            AtomicFiles.writeUtf8(to, (given.map { (h, day) -> "given ${h.id} ${h.job} $day" } + owed.map { "owed ${it.id} ${it.job}" })
                .joinToString("\n", postfix = "\n"))
        } catch (e: IOException) {
            log("Couldn't save $to: $e")
        }
    }
}
