package com.sneakyutils.secrets

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

class SecretsCoreTest {
    @TempDir lateinit var root: Path

    private val logger = Logger.getAnonymousLogger().also { it.useParentHandlers = false }
    private val logged = ArrayList<LogRecord>()
    private var next: () -> Map<String, String> = { emptyMap() }
    private val env = HashMap<String, String>()
    private lateinit var core: SecretsCore

    @BeforeEach
    fun setUp() {
        logger.addHandler(object : Handler() {
            override fun publish(record: LogRecord) { logged += record }
            override fun flush() {}
            override fun close() {}
        })
        core = SecretsCore(root, { _, _ -> next() }, logger) { env[it] }
    }

    @AfterEach
    fun tearDown() = logger.handlers.forEach(logger::removeHandler)

    private fun envDir(name: String, content: String? = VALID) {
        val dir = Files.createDirectories(root.resolve(name))
        if (content != null) Files.writeString(dir.resolve("credentials"), content)
    }

    private fun warnings() = logged.count { it.level == Level.WARNING }

    @Test
    fun oneEnvironmentDirIsPicked() {
        envDir("dev")
        envDir("empty", null)
        next = { mapOf("A" to "1") }
        val r = core.load() as LoadResult.Success
        assertEquals(setOf("A"), r.changed)
        assertEquals("dev", core.environment().get())
        assertEquals(SecretsState.CONFIGURED, core.status().state)
    }

    @Test
    fun missingRootAndNoCredentialsAreNotConfigured() {
        val missing = SecretsCore(root.resolve("nope"), { _, _ -> error("no") }, logger) { env[it] }
        assertEquals(SecretsState.NOT_CONFIGURED, (missing.load() as LoadResult.NotLoaded).state)
        missing.load()
        assertEquals(1, logged.count { it.level == Level.INFO }, "info line only once")
        envDir("dev", null)
        assertEquals(SecretsState.NOT_CONFIGURED, (core.load() as LoadResult.NotLoaded).state)
        assertEquals(0, warnings())
    }

    @Test
    fun twoEnvironmentsAreMisconfigured() {
        envDir("dev")
        envDir("prod")
        val r = core.load() as LoadResult.NotLoaded
        assertEquals(SecretsState.MISCONFIGURED, r.state)
        core.load()
        assertEquals(1, warnings())
        assertTrue(logged.single { it.level == Level.WARNING }.message.let { "dev" in it && "prod" in it })
        assertEquals(listOf("dev", "prod"), core.status().ambiguousDirs)
    }

    @Test
    fun firstLoadChangesAllThenOnlyDiffs() {
        envDir("dev")
        next = { mapOf("A" to "1", "B" to "2", "C" to "3") }
        assertEquals(setOf("A", "B", "C"), (core.load() as LoadResult.Success).changed)
        next = { mapOf("A" to "1", "B" to "9", "D" to "4") }
        assertEquals(setOf("B", "C", "D"), (core.load() as LoadResult.Success).changed)
        next = { mapOf("A" to "1", "B" to "9", "D" to "4") }
        assertEquals(emptySet<String>(), (core.load() as LoadResult.Success).changed)
    }

    @Test
    fun failedLoadKeepsValuesAndLogsOnce() {
        envDir("dev")
        next = { mapOf("A" to "1") }
        core.load()
        next = { throw SecretLoadException("login failed: HTTP 500") }
        assertTrue(core.load() is LoadResult.Failure)
        assertTrue(core.load() is LoadResult.Failure)
        assertEquals(1, warnings())
        assertEquals("1", core.get("A").get())
        assertTrue(core.status().lastAttemptFailed)
        next = { mapOf("A" to "1") }
        core.load()
        assertFalse(core.status().lastAttemptFailed)
        assertTrue(logged.any { it.message.contains("again") })
    }

    @Test
    fun missingCredentialKeysFailWithNamesOnly() {
        envDir("dev", "INFISICAL_CLIENT_ID=x\nINFISICAL_CLIENT_SECRET=topsecret\n")
        val r = core.load() as LoadResult.Failure
        assertTrue("INFISICAL_PROJECT_ID" in r.reason)
        assertFalse("topsecret" in r.reason)
    }

    @Test
    fun getFallsBackToEnvironment() {
        env["X"] = "fromenv"
        env["EMPTY"] = ""
        assertEquals("fromenv", core.get("X").get())
        assertTrue(core.get("EMPTY").isEmpty)
        assertTrue(core.get("NONE").isEmpty)
        envDir("dev")
        next = { mapOf("X" to "fromsecret") }
        core.load()
        assertEquals("fromsecret", core.get("X").get())
    }

    private companion object {
        const val VALID = "INFISICAL_CLIENT_ID=id\nINFISICAL_CLIENT_SECRET=sec\nINFISICAL_PROJECT_ID=proj\n"
    }
}
