package dev.gruebling.navi.core.model

/**
 * Login data for one Subsonic server. [serverUrl] is normalized: scheme + host (+ port, path prefix), no trailing
 * slash. [apiKey] is an OpenSubsonic API key (Navidrome: "Players & API keys"); [username] is the user it belongs to,
 * as the server reported it at login.
 */
data class ServerCredentials(
    val serverUrl: String,
    val username: String,
    val apiKey: String,
) {
    // Never print the key, not even in debug logs or crash reports.
    override fun toString(): String = "ServerCredentials(serverUrl=$serverUrl, username=$username, apiKey=***)"
}
