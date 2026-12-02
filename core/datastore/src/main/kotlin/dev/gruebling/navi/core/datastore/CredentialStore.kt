package dev.gruebling.navi.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.gruebling.navi.core.model.ServerCredentials
import javax.inject.Inject
import kotlinx.coroutines.flow.first

interface CredentialStore {
    suspend fun load(): ServerCredentials?
    suspend fun save(credentials: ServerCredentials)
    suspend fun clear()

    /** The server of the last login, also when it is no longer valid (to prefill the login screen). */
    suspend fun lastServerUrl(): String?
}

/**
 * Server URL and user name in plain text, API key encrypted with [SecretCipher].
 *
 * Builds before API keys stored the password (`password_enc`). [load] deletes it and reports no login, so those users
 * log in again with a key; the server URL stays for the login screen.
 */
class EncryptedCredentialStore @Inject constructor(
    @SessionPreferences private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
    private val base64: Base64Codec,
) : CredentialStore {

    override suspend fun load(): ServerCredentials? {
        if (dataStore.data.first().contains(LEGACY_PASSWORD)) {
            dataStore.edit {
                it.remove(LEGACY_PASSWORD)
                it.remove(USERNAME)
            }
        }
        val prefs = dataStore.data.first()
        val url = prefs[SERVER_URL] ?: return null
        val user = prefs[USERNAME] ?: return null
        val encrypted = prefs[API_KEY] ?: return null
        val apiKey = runCatching { String(cipher.decrypt(base64.decode(encrypted)), Charsets.UTF_8) }
            .getOrElse { return null } // key gone (e.g. backup restored on a new phone): log in again
        return ServerCredentials(url, user, apiKey)
    }

    override suspend fun save(credentials: ServerCredentials) {
        val encrypted = base64.encode(cipher.encrypt(credentials.apiKey.toByteArray(Charsets.UTF_8)))
        dataStore.edit {
            it[SERVER_URL] = credentials.serverUrl
            it[USERNAME] = credentials.username
            it[API_KEY] = encrypted
            it.remove(LEGACY_PASSWORD)
        }
    }

    override suspend fun clear() {
        dataStore.edit {
            it.remove(SERVER_URL)
            it.remove(USERNAME)
            it.remove(API_KEY)
            it.remove(LEGACY_PASSWORD)
        }
    }

    override suspend fun lastServerUrl(): String? = dataStore.data.first()[SERVER_URL]

    private companion object {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val API_KEY = stringPreferencesKey("api_key_enc")
        val LEGACY_PASSWORD = stringPreferencesKey("password_enc")
    }
}

/** android.util.Base64 isn't available in plain JVM unit tests; java.util.Base64 needs API 26, which is our minSdk. */
class Base64Codec @Inject constructor() {
    fun encode(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)
    fun decode(text: String): ByteArray = java.util.Base64.getDecoder().decode(text)
}
