package dev.gruebling.navi.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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

    /** Home milestones the user dismissed, as "<user>/<milestone id>". */
    val dismissedMoments: Flow<Set<String>> = dataStore.data.map { it[DISMISSED].orEmpty() }.distinctUntilChanged()

    /** Dismisses [key] and forgets keys of [user] that are no longer in [current], so the set stays small. */
    suspend fun dismissMoment(user: String, key: String, current: Set<String>) {
        dataStore.edit { p ->
            val prefix = "$user/"
            val kept = p[DISMISSED].orEmpty().filter { !it.startsWith(prefix) || it.removePrefix(prefix) in current }
            p[DISMISSED] = kept.toSet() + (prefix + key)
        }
    }

    companion object {
        private val DISMISSED = stringSetPreferencesKey("dismissed_moments")
        const val DEFAULT_URL = "https://wrapped.gruebling.dev"
        private val SITE_URL = stringPreferencesKey("listening_stats_url")
    }
}
