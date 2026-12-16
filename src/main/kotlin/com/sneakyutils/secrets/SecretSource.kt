package com.sneakyutils.secrets

/** Where secrets come from. Throws [SecretLoadException] with a short, value-free reason on failure. */
internal fun interface SecretSource {
    fun fetch(credentials: Credentials, environment: String): Map<String, String>
}

/** A failed load. The message is safe to log: no response bodies, values, client secret or token. */
internal class SecretLoadException(message: String) : Exception(message)
