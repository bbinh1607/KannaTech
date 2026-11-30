package com.example.shared.cloud

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

internal val cloudJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
class CloudApiException(val code: Int) : Exception("Cloud request failed ($code)")
class CloudApi(engine: HttpClientEngine) {
    private val client = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(cloudJson) }
        install(HttpTimeout) { requestTimeoutMillis = 20000; connectTimeoutMillis = 8000; socketTimeoutMillis = 20000 }
    }
    suspend fun authenticate(endpoint: String, body: CloudAuthRequest): CloudAuthResult {
        val response = client.post("$endpoint/auth/${if (body.name == null) "login" else "register"}") {
            contentType(ContentType.Application.Json); setBody(body)
        }
        if (response.status.value !in 200..299) throw CloudApiException(response.status.value)
        return response.body()
    }
    suspend fun exchange(endpoint: String, token: String, body: CloudRequest): CloudResponse {
        val response = client.post("$endpoint/sync") {
            bearerAuth(token); contentType(ContentType.Application.Json); setBody(body)
        }
        if (response.status.value !in 200..299) throw CloudApiException(response.status.value)
        return response.body()
    }
    fun close() { client.close() }
    suspend fun logout(endpoint: String, token: String) { client.post("$endpoint/auth/logout") { bearerAuth(token) } }
}

/** HTTP is accepted only for local development hosts on a debuggable Android build. */
fun normalizeCloudEndpoint(input: String, allowLocalHttp: Boolean): String {
    val value = input.trim().trimEnd('/')
    require(value.length in 8..2048 && !value.contains('@') && !value.contains('?') && !value.contains('#'))
    require(value.startsWith("https://") || value.startsWith("http://"))
    val url = Url(value)
    require(url.host.isNotBlank())
    val host = url.host.lowercase()
    val parts = host.split('.')
    val ipv4 = if (parts.size == 4) parts.map { it.toIntOrNull() }
        .takeIf { values -> values.all { it != null && it in 0..255 } } else null
    val local = host == "localhost" || host == "::1" || host == "[::1]" || (ipv4 != null && (
        ipv4[0] == 127 || ipv4[0] == 10 || (ipv4[0] == 192 && ipv4[1] == 168) ||
            (ipv4[0] == 172 && ipv4[1] in 16..31)))
    require(url.protocol.name == "https" || (url.protocol.name == "http" && allowLocalHttp && local))
    return if (value.endsWith("/api/v1")) value else "$value/api/v1"
}
