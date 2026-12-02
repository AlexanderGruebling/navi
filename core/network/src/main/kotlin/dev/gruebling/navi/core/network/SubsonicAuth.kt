package dev.gruebling.navi.core.network

import okhttp3.HttpUrl

/**
 * OpenSubsonic API key authentication: every request carries `apiKey` and nothing else that identifies the user
 * (the server rejects `u`, `p`, `t` or `s` next to a key).
 */
object SubsonicAuth {
    const val API_VERSION = "1.16.1"
    const val CLIENT_NAME = "Dotwave"

    /** Adds the key plus API version and client name. */
    fun HttpUrl.Builder.addAuth(apiKey: String): HttpUrl.Builder =
        addQueryParameter("apiKey", apiKey)
            .addQueryParameter("v", API_VERSION)
            .addQueryParameter("c", CLIENT_NAME)
}
