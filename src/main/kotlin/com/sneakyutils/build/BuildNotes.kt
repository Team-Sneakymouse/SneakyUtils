package com.sneakyutils.build

import com.sneakyutils.util.io.AtomicFiles
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.Plugin
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Level

/** The favourites and last used blocks of one account. Main thread. */
internal class BuildNotes {
    val favourites = LinkedHashSet<Material>()
    val recent = ArrayList<Material>()

    fun used(item: Material) {
        recent.remove(item)
        recent.add(0, item)
        while (recent.size > KEPT) recent.removeLast()
    }

    /** Makes [item] a favourite, or no longer one. */
    fun toggle(item: Material) {
        if (!favourites.remove(item)) favourites.add(item)
    }

    companion object {
        /** One page. */
        const val KEPT = 36
    }
}

/** Keeps everybody's [BuildNotes], each in its own small file. The files are read and written one after another, off the main thread. */
internal class BuildNotesFiles(private val plugin: Plugin) {
    private val folder: Path = plugin.dataFolder.toPath().resolve("build-mode")
    private val known = HashMap<UUID, BuildNotes>()

    /** Whose file isn't read yet: it isn't written before that. */
    private val reading = HashSet<UUID>()
    private val files: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "SneakyUtils-build-notes").apply { isDaemon = true } }
    }

    /** The notes of [account]. The first time they're empty until the file is read; then [read] runs. */
    fun of(account: UUID, read: () -> Unit): BuildNotes = known.getOrPut(account) {
        BuildNotes().also { notes ->
            reading += account
            files.execute {
                val yaml = file(account).takeIf(Files::exists)?.let { YamlConfiguration.loadConfiguration(it.toFile()) }
                if (!plugin.isEnabled) return@execute
                plugin.server.scheduler.runTask(plugin, Runnable {
                    reading -= account
                    if (yaml == null) return@Runnable
                    notes.favourites += yaml.getStringList("favourites").mapNotNull(Material::matchMaterial)
                    val before = yaml.getStringList("recent").mapNotNull(Material::matchMaterial)
                    for (item in before) if (item !in notes.recent && notes.recent.size < BuildNotes.KEPT) notes.recent += item
                    read()
                })
            }
        }
    }

    fun save(account: UUID) {
        val notes = known[account] ?: return
        if (account in reading) return
        val yaml = YamlConfiguration()
        yaml.set("favourites", notes.favourites.map { it.key.key })
        yaml.set("recent", notes.recent.map { it.key.key })
        val text = yaml.saveToString()
        files.execute {
            try {
                AtomicFiles.writeUtf8(file(account), text)
            } catch (e: IOException) {
                plugin.logger.log(Level.WARNING, "Couldn't save the Build Mode notes of $account", e)
            }
        }
    }

    /** Waits until everything is written. */
    fun shutdown() {
        if (known.isEmpty()) return
        files.shutdown()
        if (!files.awaitTermination(5, TimeUnit.SECONDS)) plugin.logger.warning("Some Build Mode notes weren't saved in time.")
    }

    private fun file(account: UUID) = folder.resolve("$account.yml")
}
