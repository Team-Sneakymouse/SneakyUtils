package com.sneakyutils.secrets

import com.sneakyutils.SneakyUtils
import org.bukkit.plugin.IllegalPluginAccessException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Runs the loads on one background thread (at startup and on `/secrets refresh`, never on a timer) and fires
 * [SecretsLoadedEvent] on the main thread. Loads run one after another, so a second request waits for the first.
 */
internal class SecretService(private val plugin: SneakyUtils, private val core: SecretsCore) {
    val secrets = Secrets(core)

    constructor(plugin: SneakyUtils) : this(
        plugin,
        SecretsCore(
            SecretsCore.ROOT,
            InfisicalSource(SecretsCore.DOMAIN, SecretsCore.SECRET_PATH),
            plugin.logger,
        ),
    )

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SneakyUtils-secrets").apply { isDaemon = true }
    }

    fun status() = core.status()

    fun start() = load(null)

    /** Loads in the background; [done] runs on the main thread with the result. */
    fun refresh(done: (LoadResult) -> Unit) = load(done)

    private fun load(done: ((LoadResult) -> Unit)?) {
        try {
            executor.execute {
                val result = try {
                    core.load()
                } catch (e: Exception) {
                    LoadResult.Failure("${e.javaClass.simpleName}: ${e.message}")
                }
                // The startup load has nobody to answer: only a success needs the main thread (for the event).
                if (done == null && result !is LoadResult.Success) return@execute
                try {
                    plugin.server.scheduler.runTask(plugin, Runnable {
                        if (result is LoadResult.Success) {
                            plugin.server.pluginManager.callEvent(SecretsLoadedEvent(result.changed, result.loadedAt))
                        }
                        done?.invoke(result)
                    })
                } catch (_: IllegalPluginAccessException) {
                    // Disabled while loading.
                }
            }
        } catch (_: RejectedExecutionException) {
            // Shut down.
        }
    }

    /** Takes no new loads. One in flight is not interrupted (that would log a false failure); its HTTP timeouts bound it. */
    fun shutdown() {
        executor.shutdown()
    }
}
