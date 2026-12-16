package com.sneakyutils.secrets

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress

class InfisicalSourceTest {
    private var server: HttpServer? = null
    private val creds = Credentials("cid", "csecret", "proj 1")

    private fun start(login: (HttpExchange) -> Unit, secrets: (HttpExchange) -> Unit): String {
        val s = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        s.createContext("/api/v1/auth/universal-auth/login") { login(it) }
        s.createContext("/api/v3/secrets/raw") { secrets(it) }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    private fun reply(e: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray()
        e.sendResponseHeaders(status, bytes.size.toLong())
        e.responseBody.use { it.write(bytes) }
    }

    @AfterEach
    fun tearDown() {
        server?.stop(0)
    }

    @Test
    fun loginAndFetchRoundTrip() {
        var loginBody = ""
        var auth: String? = null
        var query = ""
        val base = start(
            { loginBody = String(it.requestBody.readAllBytes()); reply(it, 200, """{"accessToken":"tok123"}""") },
            {
                auth = it.requestHeaders.getFirst("Authorization")
                query = it.requestURI.rawQuery
                reply(it, 200, """{"secrets":[{"secretKey":"A","secretValue":"1"},{"secretKey":"B","secretValue":"x y"}]}""")
            },
        )
        val result = InfisicalSource(base, "/MinecraftServer").fetch(creds, "dev")
        assertEquals(mapOf("A" to "1", "B" to "x y"), result)
        assertTrue("\"clientId\":\"cid\"" in loginBody && "\"clientSecret\":\"csecret\"" in loginBody)
        assertEquals("Bearer tok123", auth)
        assertTrue("workspaceId=proj+1" in query, query)
        assertTrue("environment=dev" in query, query)
        assertTrue("secretPath=%2FMinecraftServer" in query, query)
        assertTrue("expandSecretReferences=true" in query, query)
    }

    @Test
    fun loginFailureNamesStatusButNotBody() {
        val base = start({ reply(it, 401, "leaky-body-detail") }, { reply(it, 500, "") })
        val e = assertThrows(SecretLoadException::class.java) { InfisicalSource(base, "/p").fetch(creds, "dev") }
        assertTrue("401" in e.message!!)
        assertFalse("leaky" in e.message!!)
    }
}
