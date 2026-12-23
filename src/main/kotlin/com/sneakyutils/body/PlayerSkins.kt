package com.sneakyutils.body

import org.bukkit.plugin.java.JavaPlugin
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

/** The pictures of players' skins, fetched once each from Mojang's texture server without holding up the caller. */
class PlayerSkins internal constructor(private val plugin: JavaPlugin) : SkinSource {

    private val http: HttpClient by lazy { HttpClient.newBuilder().connectTimeout(TIMEOUT).build() }
    private val ready = ConcurrentHashMap<String, BufferedImage>()

    /** When a skin may be asked for (again), by its address. */
    private val next = ConcurrentHashMap<String, Long>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override fun get(url: String): BufferedImage? {
        ready[url]?.let { return it }
        val now = System.currentTimeMillis()
        if (now < (next[url] ?: 0L)) return null
        next[url] = now + RETRY_MS
        val address = address(url)
        if (address == null) {
            failed += url
            return null
        }
        http.sendAsync(HttpRequest.newBuilder(address).timeout(TIMEOUT).build(), HttpResponse.BodyHandlers.ofByteArray())
            .thenAccept { answer ->
                check(answer.statusCode() == 200) { "status ${answer.statusCode()}" }
                val image = ImageIO.read(ByteArrayInputStream(answer.body()))
                check(image != null && SkinPart.fits(image)) { "not a skin" }
                if (ready.size >= MOST) ready.clear()
                ready[url] = image
                next.remove(url)
                failed.remove(url)
            }
            .exceptionally { e ->
                if (failed.size >= MOST) failed.clear()
                if (failed.add(url)) plugin.logger.warning("Couldn't fetch a player skin, trying again later: ${e.cause ?: e}")
                null
            }
        return null
    }

    override fun failed(url: String): Boolean = url in failed

    internal fun shutdown() {
        ready.clear()
        next.clear()
        failed.clear()
    }

    companion object {
        private const val HOST = "textures.minecraft.net"
        private const val RETRY_MS = 15_000L
        private const val MOST = 256
        private val TIMEOUT: Duration = Duration.ofSeconds(10)

        /** [url] over https when it is on Mojang's texture server (profiles still say http), else null. */
        internal fun address(url: String): URI? = runCatching { URI(url) }.getOrNull()
            ?.takeIf { it.host == HOST }?.let { URI("https", HOST, it.path, null) }
    }
}

/** Where a [BodyLook] gets skins from: [PlayerSkins], or a test's own. */
interface SkinSource {
    /** The skin at [url], or null while it isn't here yet: asking starts fetching it. */
    fun get(url: String): BufferedImage?

    /** Whether the last try to fetch [url] failed (it is tried again later). */
    fun failed(url: String): Boolean = false
}
