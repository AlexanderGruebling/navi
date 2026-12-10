package dev.gruebling.navi.core.network.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.gruebling.navi.core.network.ListeningStatsApi
import dev.gruebling.navi.core.network.PlayEventsApi
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object ListeningStatsModule {
    @Provides
    @Singleton
    fun listeningStatsApi(client: OkHttpClient, json: Json): ListeningStatsApi = ListeningStatsApi.create(client, json)

    @Provides
    @Singleton
    fun playEventsApi(client: OkHttpClient, json: Json): PlayEventsApi = PlayEventsApi.create(client, json)
}
