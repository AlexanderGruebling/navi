package dev.gruebling.navi.core.network

import dev.gruebling.navi.core.network.model.ArtistJourneysDto
import dev.gruebling.navi.core.network.model.ListeningStatsDto
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Url

/**
 * Listening stats for the "You" tab: one JSON file per user at `<stats site>/app/<user>.json` (homelab `wrapped
 * --app`, refreshed hourly). Another host than the Subsonic server, so requests carry no credentials.
 */
interface ListeningStatsApi {
    @GET
    suspend fun stats(@Url url: String): ListeningStatsDto

    /** `<stats site>/app/<user>-artists.json`: the artist page's "Your journey". */
    @GET
    suspend fun artists(@Url url: String): ArtistJourneysDto

    companion object {
        fun create(client: OkHttpClient, json: Json): ListeningStatsApi =
            Retrofit.Builder()
                // Never used: every call passes an absolute @Url.
                .baseUrl(SubsonicUrls.PLACEHOLDER_BASE_URL)
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(ListeningStatsApi::class.java)
    }
}
