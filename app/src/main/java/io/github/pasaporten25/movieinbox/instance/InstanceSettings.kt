package io.github.pasaporten25.movieinbox.instance

import android.content.Context
import androidx.core.content.edit

/** Which instance the shell opens, and the pin that may stand in for a CA. */
data class InstanceConfig(val address: InstanceAddress, val pin: String)

/**
 * Plain preferences, on purpose: an origin and a public-key pin are not secrets (the pin
 * is printed by `movie-inbox tls init` and travels in a QR). Invariant 4 still holds:
 * no token, password or cookie is ever written here. The web session lives in the
 * WebView's own cookie store, and `allowBackup="false"` keeps both off backups.
 */
class InstanceSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): InstanceConfig? {
        val origin = prefs.getString(KEY_ORIGIN, null) ?: return null
        val address = (InstanceAddress.parse(origin) as? AddressResult.Valid)?.address ?: return null
        return InstanceConfig(address, prefs.getString(KEY_PIN, "").orEmpty())
    }

    fun save(config: InstanceConfig) {
        prefs.edit {
            putString(KEY_ORIGIN, config.address.origin)
            putString(KEY_PIN, config.pin)
        }
    }

    private companion object {
        const val FILE = "instance"
        const val KEY_ORIGIN = "origin"
        const val KEY_PIN = "certificate_pin"
    }
}
