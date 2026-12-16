package com.sneakyutils.secrets

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.Optional
import java.util.logging.Level
import java.util.logging.Logger

internal enum class SecretsState { PENDING, CONFIGURED, NOT_CONFIGURED, MISCONFIGURED }

/** A snapshot for `/secrets`. Names only, never values. */
internal class SecretsStatus(
    val state: SecretsState,
    val environment: String?,
    val names: List<String>,
    val lastLoaded: Instant?,
    val lastAttemptFailed: Boolean,
    val ambiguousDirs: List<String>,
)

internal sealed class LoadResult {
    /** [changed]: names added, removed or changed since the previous good load (all names on the first). */
    class Success(val changed: Set<String>, val loadedAt: Instant, val count: Int) : LoadResult()
    class Failure(val reason: String) : LoadResult()
    /** No load was attempted: no credentials, or more than one environment folder. */
    class NotLoaded(val state: SecretsState) : LoadResult()
}

/**
 * Decision logic without Bukkit: credentials discovery, diffing, keep-last-good and log-once state.
 * [load] blocks (HTTP) so callers run it off the main thread; calls run one at a time.
 */
internal class SecretsCore(
    private val root: Path,
    private val source: SecretSource,
    private val logger: Logger,
    private val env: (String) -> String? = System::getenv,
) {
    @Volatile private var values: Map<String, String> = emptyMap()
    @Volatile private var loadedAt: Instant? = null
    @Volatile private var environment: String? = null
    @Volatile private var state = SecretsState.PENDING
    @Volatile private var failed = false
    @Volatile private var ambiguous: List<String> = emptyList()

    // Log-once state, only touched inside the load lock.
    private var notConfiguredLogged = false
    private var misconfiguredLogged: List<String>? = null
    private var failureLogged = false

    fun get(name: String): Optional<String> {
        values[name]?.takeIf { it.isNotEmpty() }?.let { return Optional.of(it) }
        return Optional.ofNullable(env(name)?.takeIf { it.isNotEmpty() })
    }

    fun lastLoaded(): Optional<Instant> = Optional.ofNullable(loadedAt)

    fun environment(): Optional<String> = Optional.ofNullable(environment)

    fun status(): SecretsStatus {
        val current = values
        return SecretsStatus(state, environment, current.keys.sorted(), loadedAt, failed, ambiguous)
    }

    @Synchronized
    fun load(): LoadResult {
        val dirs = try {
            findEnvironmentDirs()
        } catch (e: Exception) {
            return failure("cannot read $root: ${e.javaClass.simpleName}: ${e.message}")
        }
        if (dirs.isEmpty()) {
            state = SecretsState.NOT_CONFIGURED
            environment = null
            ambiguous = emptyList()
            if (!notConfiguredLogged) {
                notConfiguredLogged = true
                logger.info("no Infisical credentials under $root; Secrets.get reads environment variables only")
            }
            return LoadResult.NotLoaded(SecretsState.NOT_CONFIGURED)
        }
        if (dirs.size > 1) {
            state = SecretsState.MISCONFIGURED
            environment = null
            ambiguous = dirs
            if (misconfiguredLogged != dirs) {
                misconfiguredLogged = dirs
                logger.warning("more than one Infisical environment folder under $root (${dirs.joinToString(", ")}); not loading, Secrets.get reads environment variables only")
            }
            return LoadResult.NotLoaded(SecretsState.MISCONFIGURED)
        }
        val slug = dirs[0]
        state = SecretsState.CONFIGURED
        ambiguous = emptyList()
        environment = slug

        val parsed = try {
            Credentials.parse(Files.readString(root.resolve(slug).resolve(CREDENTIALS_FILE)))
        } catch (e: Exception) {
            return failure("cannot read credentials for $slug: ${e.javaClass.simpleName}")
        }
        val credentials = parsed.credentials
            ?: return failure("credentials for $slug miss ${parsed.missingKeys.joinToString(", ")}")

        val fresh = try {
            source.fetch(credentials, slug).toMap()
        } catch (e: SecretLoadException) {
            return failure(e.message ?: "load failed")
        } catch (e: Exception) {
            return failure("${e.javaClass.simpleName}: ${e.message}")
        }

        val old = values
        val changed = LinkedHashSet<String>()
        for ((k, v) in fresh) if (old[k] != v) changed += k
        for (k in old.keys) if (k !in fresh) changed += k
        val now = Instant.now()
        values = fresh
        loadedAt = now
        failed = false
        if (failureLogged) {
            failureLogged = false
            logger.info("Infisical secrets loaded again after a failure")
        }
        logger.info("Loaded ${fresh.size} secrets from Infisical ($slug); changed: ${changed.sorted().ifEmpty { listOf("none") }.joinToString(", ")}")
        return LoadResult.Success(changed, now, fresh.size)
    }

    private fun failure(reason: String): LoadResult.Failure {
        failed = true
        if (!failureLogged) {
            failureLogged = true
            logger.log(Level.WARNING, "Infisical load failed: $reason; keeping the last good secrets")
        }
        return LoadResult.Failure(reason)
    }

    /** Names of the subdirectories of [root] holding a regular file named `credentials`, sorted. */
    private fun findEnvironmentDirs(): List<String> {
        if (!Files.isDirectory(root)) return emptyList()
        Files.list(root).use { stream ->
            return stream
                .filter { Files.isDirectory(it) && Files.isRegularFile(it.resolve(CREDENTIALS_FILE)) }
                .map { it.fileName.toString() }
                .sorted()
                .toList()
        }
    }

    companion object {
        const val CREDENTIALS_FILE = "credentials"
        val ROOT: Path = Path.of("/docker/pelican/mounts/infisical")
        const val DOMAIN = "https://infisical.sneakyrp.com"
        const val SECRET_PATH = "/MinecraftServer"
    }
}
