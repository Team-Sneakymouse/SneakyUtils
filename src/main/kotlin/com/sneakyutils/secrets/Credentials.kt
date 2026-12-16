package com.sneakyutils.secrets

/** The machine identity read from a `credentials` file. Never logged, never put in an exception message. */
internal class Credentials(val clientId: String, val clientSecret: String, val projectId: String) {
    // Keep the secret out of accidental string conversions.
    override fun toString() = "Credentials(projectId=$projectId)"

    companion object {
        const val KEY_CLIENT_ID = "INFISICAL_CLIENT_ID"
        const val KEY_CLIENT_SECRET = "INFISICAL_CLIENT_SECRET"
        const val KEY_PROJECT_ID = "INFISICAL_PROJECT_ID"
        private val REQUIRED = listOf(KEY_CLIENT_ID, KEY_CLIENT_SECRET, KEY_PROJECT_ID)

        /** `KEY=value` lines; blanks and `#` lines skipped; split on the first `=`; trimmed; no quoting. */
        fun parseLines(text: String): Map<String, String> {
            val out = HashMap<String, String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val eq = line.indexOf('=')
                if (eq < 0) continue
                out[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
            }
            return out
        }

        /** The credentials, or the names of the required keys that are missing or empty. */
        fun parse(text: String): ParseResult {
            val map = parseLines(text)
            val missing = REQUIRED.filter { map[it].isNullOrEmpty() }
            if (missing.isNotEmpty()) return ParseResult(null, missing)
            return ParseResult(Credentials(map.getValue(KEY_CLIENT_ID), map.getValue(KEY_CLIENT_SECRET), map.getValue(KEY_PROJECT_ID)), emptyList())
        }
    }

    class ParseResult(val credentials: Credentials?, val missingKeys: List<String>)
}
