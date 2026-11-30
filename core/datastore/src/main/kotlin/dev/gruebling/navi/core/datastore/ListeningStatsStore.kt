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

/**
 * Address of the listening-stats site (homelab Wrapped, "You" tab). A device setting like the release feed URL: it
 * stays on logout.
 */
@Singleton
class ListeningStatsStore @Inject constructor(
    @SettingsPreferences private val dataStore: DataStore<Preferences>,
) {
    /** Base URL; blank = feature off. Unset = [DEFAULT_URL]. */
    val siteUrl: Flow<String> = dataStore.data.map { it[SITE_URL] ?: DEFAULT_URL }.distinctUntilChanged()

    suspend fun setSiteUrl(url: String) {
        dataStore.edit { it[SITE_URL] = url.trim() }
    }

    companion object {
        const val DEFAULT_URL = "https://wrapped.gruebling.dev"
        private val SITE_URL = stringPreferencesKey("listening_stats_url")
    }
}
