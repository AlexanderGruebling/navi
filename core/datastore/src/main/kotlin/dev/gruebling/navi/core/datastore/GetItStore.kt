package dev.gruebling.navi.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Address of the getit service ("Get it"). A device setting like the release feed URL: it stays on logout. */
@Singleton
class GetItStore @Inject constructor(
    @SettingsPreferences private val dataStore: DataStore<Preferences>,
) {
    /** Base URL; blank = feature off. Unset = [DEFAULT_URL]. */
    val serverUrl: Flow<String> = dataStore.data.map { it[SERVER_URL] ?: DEFAULT_URL }.distinctUntilChanged()

    suspend fun setServerUrl(url: String) {
        dataStore.edit { it[SERVER_URL] = url.trim() }
    }

    companion object {
        const val DEFAULT_URL = "https://get.gruebling.dev"
        private val SERVER_URL = stringPreferencesKey("get_it_server_url")
    }
}
