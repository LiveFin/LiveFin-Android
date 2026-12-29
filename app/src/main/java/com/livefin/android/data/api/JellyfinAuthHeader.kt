package com.livefin.android.data.api

import java.net.URI
import java.net.URLEncoder

object JellyfinUrlUtils {
    private val ipv4Regex = Regex("^[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}(:[0-9]+)?(/.*)?$")

    fun normalizeServerUrl(raw: String): String {
        var trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            val useHttp = ipv4Regex.matches(trimmed) ||
                trimmed.startsWith("[") ||
                lower.startsWith("localhost") ||
                lower.contains(".local")
            trimmed = (if (useHttp) "http://" else "https://") + trimmed
        }
        return trimmed.trimEnd('/')
    }

    fun isValidHttpUrl(raw: String): Boolean {
        val candidate = raw.trim()
        if (candidate.isEmpty()) return false
        return runCatching {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun buildAuthorizationHeader(
        client: String = "LiveFin",
        device: String,
        deviceId: String,
        version: String,
        token: String? = null
    ): String {
        val safeDevice = device.replace("\"", "").ifBlank { "Android" }
        val parts = mutableListOf(
            "Client=\"$client\"",
            "Device=\"$safeDevice\"",
            "DeviceId=\"$deviceId\"",
            "Version=\"$version\""
        )
        if (!token.isNullOrBlank()) {
            parts.add("Token=\"$token\"")
        }
        return "MediaBrowser ${parts.joinToString(", ")}"
    }

    fun buildAbsoluteUrl(serverUrl: String, relativeOrAbsolute: String): String {
        val cleaned = stripControlChars(relativeOrAbsolute.trim())
        if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            return replaceLocalhostWithServerHost(cleaned, serverUrl)
        }
        val base = serverUrl.trimEnd('/')
        val baseUri = runCatching { URI(base) }.getOrNull()
        val basePath = baseUri?.rawPath?.trimEnd('/').orEmpty()
        val rel = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
        return if (basePath.isNotEmpty() && rel.startsWith("$basePath/")) {
            val origin = buildOrigin(baseUri!!)
            origin + rel
        } else {
            base + rel
        }
    }

    fun replaceLocalhostWithServerHost(candidateUrl: String, serverUrl: String): String {
        val candUri = runCatching { URI(candidateUrl) }.getOrNull() ?: return candidateUrl
        val host = candUri.host?.lowercase() ?: return candidateUrl
        if (host != "localhost" && host != "127.0.0.1" && host != "::1") {
            return candidateUrl
        }
        val srvUri = runCatching { URI(serverUrl) }.getOrNull() ?: return candidateUrl
        val origin = buildOrigin(srvUri)
        val path = candUri.rawPath.orEmpty()
        val query = candUri.rawQuery?.let { "?$it" }.orEmpty()
        return "$origin$path$query"
    }

    fun ensureApiKeyParam(url: String, apiKey: String): String {
        if (apiKey.isBlank()) return url
        val lower = url.lowercase()
        if (lower.contains("api_key=") || lower.contains("apikey=")) return url
        val sep = if (url.contains("?")) "&" else "?"
        val encoded = URLEncoder.encode(apiKey, "UTF-8")
        return "${url}${sep}ApiKey=$encoded"
    }

    fun extractQueryParamIgnoreCase(url: String, paramName: String): String? {
        val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
        return query.split("&").firstNotNullOfOrNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val key = pair.substring(0, idx)
                if (key.equals(paramName, ignoreCase = true)) {
                    pair.substring(idx + 1)
                } else null
            }
        }
    }

    fun stripControlChars(input: String): String = buildString(input.length) {
        for (ch in input) {
            val code = ch.code
            if (code >= 0x20 && code != 0x7F && ch != '\u2028' && ch != '\u2029' && ch != '\uFEFF') {
                append(ch)
            }
        }
    }

    private fun buildOrigin(uri: URI): String {
        val scheme = uri.scheme ?: "http"
        val host = uri.host ?: ""
        val port = if (uri.port != -1) ":${uri.port}" else ""
        return "$scheme://$host$port"
    }
}
