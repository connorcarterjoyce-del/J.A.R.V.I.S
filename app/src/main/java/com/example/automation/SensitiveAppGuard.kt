package com.example.automation

import java.util.Locale

/**
 * Protects banking, wallet, authenticator, password manager, and FLAG_SECURE windows
 * from Accessibility reading, screen history logging, and cloud vision capture.
 */
object SensitiveAppGuard {

    private val DEFAULT_EXCLUDED_SUBSTRINGS = listOf(
        "bank", "wallet", "pay", "chase", "barclays", "hsbc", "monzo", "revolut",
        "starling", "lloyds", "natwest", "santander", "paypal", "venmo", "cashapp",
        "coinbase", "binance", "kraken", "robinhood", "bitwarden", "1password",
        "lastpass", "dashlane", "keepass", "authenticator", "authy", "samsungpass",
        "spass", "keychain", "credential", "finance", "crypto", "broker"
    )

    private val EXACT_EXCLUDED_PACKAGES = setOf(
        "com.google.android.apps.walletnfcrel",
        "com.samsung.android.spay",
        "com.samsung.android.samsungpass",
        "com.samsung.android.authfw",
        "com.android.settings.password",
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "com.lastpass.lpandroid"
    )

    fun parseExtraExclusions(raw: String): Set<String> {
        return raw.split(",", "\n", ";")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun isPackageSensitive(packageName: String, extraExclusionsRaw: String = ""): Boolean {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        if (pkg.isEmpty()) return false
        if (pkg in EXACT_EXCLUDED_PACKAGES) return true
        val extras = parseExtraExclusions(extraExclusionsRaw)
        if (extras.any { pkg == it || pkg.contains(it) }) return true
        return DEFAULT_EXCLUDED_SUBSTRINGS.any { token ->
            pkg.contains(".$token") || pkg.contains("${token}.") || pkg.endsWith(token) ||
                (token.length >= 6 && pkg.contains(token))
        }
    }

    fun redactTextIfSensitive(
        rawText: String,
        isPasswordField: Boolean,
        isSecureWindow: Boolean = false
    ): String {
        if (isSecureWindow) return "[REDACTED: FLAG_SECURE protected window]"
        if (isPasswordField) return "[REDACTED: password field]"
        // Also redact obvious card numbers or 6-8 digit OTP patterns
        return rawText
            .replace(Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}\b"""), "[REDACTED CARD]")
            .replace(Regex("""(?i)\b(otp|code|pin|verification)\s*[:#-]?\s*\d{4,8}\b"""), "$1: [REDACTED]")
    }
}
