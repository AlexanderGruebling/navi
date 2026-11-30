package dev.gruebling.navi.core.network.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.gruebling.navi.core.network.GetItApi
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object GetItModule {
    @Provides
    @Singleton
    fun getItApi(client: OkHttpClient, json: Json): GetItApi = GetItApi.create(client, json)
}
