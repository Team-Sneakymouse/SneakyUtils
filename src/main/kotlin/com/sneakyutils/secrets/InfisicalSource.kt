package com.sneakyutils.secrets

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

/** Universal-auth login, then one raw secrets listing. Logs in on every load; no token is kept. */
internal class InfisicalSource(
    private val baseUrl: String,
    private val secretPath: String,
) : SecretSource {
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    override fun fetch(credentials: Credentials, environment: String): Map<String, String> {
        val token = login(credentials)
        val query = "workspaceId=" + enc(credentials.projectId) +
            "&environment=" + enc(environment) +
            "&secretPath=" + enc(secretPath) +
            "&expandSecretReferences=true"
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/api/v3/secrets/raw?$query"))
            .timeout(REQUEST_TIMEOUT)
            .header("Authorization", "Bearer $token")
            .GET()
            .build()
        val body = send(request, "fetch")
        try {
            val out = LinkedHashMap<String, String>()
            for (element in JsonParser.parseString(body).asJsonObject.getAsJsonArray("secrets")) {
                val o = element.asJsonObject
                out[o.get("secretKey").asString] = o.get("secretValue").asString
            }
            return out
        } catch (e: RuntimeException) {
            throw SecretLoadException("unexpected secrets response format")
        }
    }

    private fun login(credentials: Credentials): String {
        val json = JsonObject()
        json.addProperty("clientId", credentials.clientId)
        json.addProperty("clientSecret", credentials.clientSecret)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/api/v1/auth/universal-auth/login"))
            .timeout(REQUEST_TIMEOUT)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
            .build()
        val body = send(request, "login")
        try {
            return JsonParser.parseString(body).asJsonObject.get("accessToken").asString
        } catch (e: RuntimeException) {
            throw SecretLoadException("unexpected login response format")
        }
    }

    private fun send(request: HttpRequest, step: String): String {
        val response = try {
            client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw SecretLoadException("$step interrupted")
        } catch (e: IOException) {
            throw SecretLoadException("$step failed: ${e.javaClass.simpleName}: ${e.message}")
        }
        if (response.statusCode() !in 200..299) throw SecretLoadException("$step failed: HTTP ${response.statusCode()}")
        return response.body()
    }

    private fun enc(v: String) = URLEncoder.encode(v, StandardCharsets.UTF_8)

    private companion object {
        val REQUEST_TIMEOUT: Duration = Duration.ofSeconds(15)
    }
}
