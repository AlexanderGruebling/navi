package dev.gruebling.navi.core.network

import dev.gruebling.navi.core.network.model.PlayEventBatchDto
import dev.gruebling.navi.core.network.model.PlayEventResultDto
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * Player events for the stats site (homelab `listen-events`, `<stats site>/api/events`): how songs ended, how long
 * they were heard and where they were played from. The URL carries the music server's API key ([GetItUrls]), which
 * the service checks against Navidrome to know whose events they are.
 */
interface PlayEventsApi {
    @POST
    suspend fun send(@Url url: String, @Body body: PlayEventBatchDto): PlayEventResultDto

    companion object {
        fun create(client: OkHttpClient, json: Json): PlayEventsApi =
            Retrofit.Builder()
                // Never used: every call passes an absolute @Url.
                .baseUrl(SubsonicUrls.PLACEHOLDER_BASE_URL)
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(PlayEventsApi::class.java)
    }
}
