package com.jellio.android.data

import com.squareup.moshi.Moshi

// Only an absolute http(s) address with a host counts; anything else means "not set".
fun cleanForgotPasswordUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.any { it.isWhitespace() }) return null
    val lower = value.lowercase()
    val rest = when {
        lower.startsWith("http://") -> value.substring(7)
        lower.startsWith("https://") -> value.substring(8)
        else -> return null
    }
    val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    if (host.isEmpty() || host.startsWith(":") || host.startsWith("@")) return null
    return value
}

// Body of GET /Jellio/auth/config; the key may be camelCase or PascalCase.
fun parseForgotPasswordUrl(json: String?): String? {
    if (json.isNullOrBlank()) return null
    return try {
        val map = Moshi.Builder().build().adapter(Any::class.java).fromJson(json) as? Map<*, *>
        val entry = map?.entries?.firstOrNull { (it.key as? String)?.equals("forgotPasswordUrl", ignoreCase = true) == true }
        cleanForgotPasswordUrl(entry?.value as? String)
    } catch (err: Exception) {
        null
    }
}
