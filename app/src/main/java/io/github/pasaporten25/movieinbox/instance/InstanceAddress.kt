package io.github.pasaporten25.movieinbox.instance

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * The origin of a Movie Inbox instance: scheme, host and port, nothing else. Normalized
 * the way the server normalizes `--public-origin` (lower-case host, default port
 * dropped), so the shell and the server agree on what "the same origin" is.
 */
data class InstanceAddress(val scheme: String, val host: String, val port: Int) {
    val isCleartext: Boolean get() = scheme == "http"

    val origin: String
        get() {
            val authority = if (host.contains(':')) "[$host]" else host
            return if (port == defaultPort(scheme)) "$scheme://$authority" else "$scheme://$authority:$port"
        }

    /** The page the shell opens: the server redirects to `/login` without a session. */
    val startUrl: String get() = "$origin/"

    /** Whether [url] belongs to this instance; anything else opens outside the app. */
    fun owns(url: String): Boolean {
        val other = parseUrl(url) ?: return false
        return other == this
    }

    companion object {
        fun parse(raw: String): AddressResult {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return AddressResult.Invalid(AddressProblem.EMPTY)
            // "192.168.0.34:8090" or "casa.local:8090" would otherwise parse as a scheme.
            if (!trimmed.contains("://")) return AddressResult.Invalid(AddressProblem.MISSING_SCHEME)
            val text = trimmed.removeSuffix("/")
            val uri = try {
                URI(text)
            } catch (_: URISyntaxException) {
                return AddressResult.Invalid(AddressProblem.MALFORMED)
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
                ?: return AddressResult.Invalid(AddressProblem.MISSING_SCHEME)
            if (scheme != "http" && scheme != "https") {
                return AddressResult.Invalid(AddressProblem.UNSUPPORTED_SCHEME)
            }
            if (uri.isOpaque || uri.host.isNullOrEmpty()) {
                return AddressResult.Invalid(AddressProblem.MALFORMED)
            }
            if (uri.rawUserInfo != null) return AddressResult.Invalid(AddressProblem.CREDENTIALS)
            if (!uri.rawPath.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) {
                return AddressResult.Invalid(AddressProblem.PATH)
            }
            return AddressResult.Valid(fromUri(scheme, uri))
        }

        /** Origin of any http(s) URL, or null for other schemes (`mailto:`, `blob:`...). */
        fun parseUrl(url: String): InstanceAddress? {
            val uri = try {
                URI(url)
            } catch (_: URISyntaxException) {
                return null
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrEmpty()) return null
            return fromUri(scheme, uri)
        }

        private fun fromUri(scheme: String, uri: URI): InstanceAddress {
            val host = uri.host.removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT).trimEnd('.')
            val port = if (uri.port == -1) defaultPort(scheme) else uri.port
            return InstanceAddress(scheme, host, port)
        }

        private fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80
    }
}

sealed interface AddressResult {
    data class Valid(val address: InstanceAddress) : AddressResult
    data class Invalid(val problem: AddressProblem) : AddressResult
}

enum class AddressProblem { EMPTY, MALFORMED, MISSING_SCHEME, UNSUPPORTED_SCHEME, CREDENTIALS, PATH }
