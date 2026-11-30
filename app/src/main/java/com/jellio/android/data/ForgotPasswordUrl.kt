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

enum class ForgotPasswordMode { CODE, EMAIL }

data class ForgotPasswordConfig(val url: String?, val mode: ForgotPasswordMode) {
    companion object {
        val DEFAULT = ForgotPasswordConfig(null, ForgotPasswordMode.CODE)
    }
}

// Blank, missing or unknown values mean the reset-code flow.
fun parseForgotPasswordMode(raw: String?): ForgotPasswordMode =
    if (raw?.trim().equals("email", ignoreCase = true)) ForgotPasswordMode.EMAIL else ForgotPasswordMode.CODE

// Body of GET /Jellio/auth/config; keys may be camelCase or PascalCase.
fun parseForgotPasswordConfig(json: String?): ForgotPasswordConfig {
    if (json.isNullOrBlank()) return ForgotPasswordConfig.DEFAULT
    return try {
        val map = Moshi.Builder().build().adapter(Any::class.java).fromJson(json) as? Map<*, *>
            ?: return ForgotPasswordConfig.DEFAULT
        fun field(name: String) = map.entries.firstOrNull { (it.key as? String)?.equals(name, ignoreCase = true) == true }?.value as? String
        ForgotPasswordConfig(cleanForgotPasswordUrl(field("forgotPasswordUrl")), parseForgotPasswordMode(field("forgotPasswordMode")))
    } catch (err: Exception) {
        ForgotPasswordConfig.DEFAULT
    }
}

fun parseForgotPasswordUrl(json: String?): String? = parseForgotPasswordConfig(json).url
