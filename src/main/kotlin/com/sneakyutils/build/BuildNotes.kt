package com.sneakyutils.build

import com.sneakyutils.util.io.AtomicFiles
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

/** The favourites and last used blocks of one account, in its own small file. */
internal class BuildNotes(private val file: Path, private val logger: Logger) {
    val favourites = LinkedHashSet<Material>()
    val recent = ArrayList<Material>()

    init {
        if (Files.exists(file)) {
            val yaml = YamlConfiguration.loadConfiguration(file.toFile())
            yaml.getStringList("favourites").mapNotNullTo(favourites, Material::matchMaterial)
            yaml.getStringList("recent").mapNotNullTo(recent, Material::matchMaterial)
        }
    }

    fun used(item: Material) {
        recent.remove(item)
        recent.add(0, item)
        while (recent.size > KEPT) recent.removeLast()
    }

    /** Makes [item] a favourite, or no longer one. */
    fun toggle(item: Material) {
        if (!favourites.remove(item)) favourites.add(item)
        save()
    }

    fun save() {
        val yaml = YamlConfiguration()
        yaml.set("favourites", favourites.map { it.key.key })
        yaml.set("recent", recent.map { it.key.key })
        try {
            AtomicFiles.writeUtf8(file, yaml.saveToString())
        } catch (e: IOException) {
            logger.log(Level.WARNING, "Couldn't save $file", e)
        }
    }

    companion object {
        /** One page. */
        const val KEPT = 36

        fun fileOf(folder: Path, account: UUID): Path = folder.resolve("build-mode/$account.yml")
    }
}
