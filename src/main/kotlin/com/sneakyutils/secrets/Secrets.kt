package com.sneakyutils.secrets

import java.time.Instant
import java.util.Optional

/**
 * Secrets loaded from Infisical, with environment variables as the fallback (`docs/secrets.md`).
 * Obtain it with `SneakyUtils.getSecrets()`. Safe to call from any thread.
 */
class Secrets internal constructor(private val core: SecretsCore) {
    /**
     * The value from the last good Infisical load, else the environment variable of that name. Empty when neither has
     * a non-empty value (Infisical down at startup, first load not finished yet): handle it.
     */
    fun get(name: String): Optional<String> = core.get(name)

    /** When the last successful Infisical load finished. */
    fun lastLoaded(): Optional<Instant> = core.lastLoaded()

    /** The Infisical environment slug found under the credentials root. */
    fun environment(): Optional<String> = core.environment()
}
