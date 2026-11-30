package dev.gruebling.navi.core.network

import dev.gruebling.navi.core.model.ServerCredentials
import dev.gruebling.navi.core.network.model.GetItCreateDto
import dev.gruebling.navi.core.network.model.GetItRequestDto
import dev.gruebling.navi.core.network.model.GetItRequestsDto
import dev.gruebling.navi.core.network.model.GetItSearchDto
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * The getit service ("Get it"): download requests for releases that aren't in the library. It lives on its own host
 * (a URL the user sets), so every call passes an absolute URL from [GetItUrls], which carries the same Subsonic token
 * auth as the music server: the service checks it against Navidrome, so it knows who asks without a password of its own.
 */
interface GetItApi {
    @GET
    suspend fun search(@Url url: String): GetItSearchDto

    @GET
    suspend fun requests(@Url url: String): GetItRequestsDto

    @POST
    suspend fun create(@Url url: String, @Body body: GetItCreateDto): GetItRequestDto

    @POST
    suspend fun retry(@Url url: String): GetItRequestDto

    companion object {
        fun create(client: OkHttpClient, json: Json): GetItApi =
            Retrofit.Builder()
                // Never used: every call passes an absolute @Url.
                .baseUrl(SubsonicUrls.PLACEHOLDER_BASE_URL)
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GetItApi::class.java)
    }
}

object GetItUrls {
    /** `<base>/api/<path>?…&u=…&t=…&s=…`. A fresh salt per call, like every Subsonic request. */
    fun build(
        baseUrl: String,
        credentials: ServerCredentials,
        path: List<String>,
        query: List<Pair<String, String>> = emptyList(),
        salt: String = SubsonicAuth.newSalt(),
    ): HttpUrl {
        val builder = baseUrl.trim().trimEnd('/').toHttpUrl().newBuilder().addPathSegment("api")
        path.forEach(builder::addPathSegment)
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder
            .addQueryParameter("u", credentials.username)
            .addQueryParameter("t", SubsonicAuth.token(credentials.password, salt))
            .addQueryParameter("s", salt)
            .addQueryParameter("v", SubsonicAuth.API_VERSION)
            .addQueryParameter("c", SubsonicAuth.CLIENT_NAME)
            .build()
    }
}
