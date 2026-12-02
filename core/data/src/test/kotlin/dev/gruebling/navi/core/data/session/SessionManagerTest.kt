package dev.gruebling.navi.core.data.session

import dev.gruebling.navi.core.datastore.CredentialStore
import dev.gruebling.navi.core.model.ServerCredentials
import dev.gruebling.navi.core.network.SubsonicApi
import dev.gruebling.navi.core.network.SubsonicClientFactory
import dev.gruebling.navi.core.network.SubsonicRequestInterceptor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SessionManagerTest {
    private val server = MockWebServer()
    private val store = FakeCredentialStore()
    private lateinit var api: SubsonicApi
    private var session: SessionManager? = null

    private class FakeCredentialStore(var saved: ServerCredentials? = null) : CredentialStore {
        override suspend fun load() = saved
        override suspend fun save(credentials: ServerCredentials) { saved = credentials }
        override suspend fun clear() { saved = null }
        override suspend fun lastServerUrl() = saved?.serverUrl
    }

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .addInterceptor(SubsonicRequestInterceptor { session!! })
            .build()
        api = SubsonicClientFactory.createApi(client)
    }

    @After
    fun tearDown() = server.close()

    private fun TestScope.newSession(): SessionManager =
        SessionManager(api, store, this).also { session = it }

    private val serverUrl get() = server.url("/").toString()

    private fun respond(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private val ok = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.65.0","openSubsonic":true}}"""
    private val tokenInfo = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.65.0","openSubsonic":true,"tokenInfo":{"username":"anna"}}}"""
    private val invalidKey = """{"subsonic-response":{"status":"failed","version":"1.16.1","error":{"code":44,"message":"Invalid API key"}}}"""
    private val missingUser = """{"subsonic-response":{"status":"failed","version":"1.16.1","error":{"code":10,"message":"required parameter 'u' is missing"}}}"""

    @Test
    fun `restores a saved login at startup`() = runTest {
        store.saved = ServerCredentials("https://music.example.com", "anna", "nds_annakey123456789abcd")
        val s = newSession()
        advanceUntilIdle()
        assertEquals(SessionState.LoggedIn("https://music.example.com", "anna"), s.state.value)
        assertEquals("nds_annakey123456789abcd", s.current()?.apiKey)
    }

    @Test
    fun `logged out when nothing is saved`() = runTest {
        val s = newSession()
        advanceUntilIdle()
        assertEquals(SessionState.LoggedOut, s.state.value)
        assertNull(s.current())
    }

    @Test
    fun `successful login is saved and used for later requests`() = runTest {
        val s = newSession(); advanceUntilIdle()
        respond(tokenInfo)
        val result = s.login(serverUrl, " nds_annakey123456789abcd ")
        assertEquals(LoginResult.Success("navidrome", "0.65.0", true), result)
        val login = server.takeRequest().url
        assertEquals("/rest/tokenInfo", login.encodedPath)
        assertEquals("nds_annakey123456789abcd", login.queryParameter("apiKey"))
        assertEquals("anna", store.saved?.username) // from tokenInfo, never typed in
        assertEquals("nds_annakey123456789abcd", store.saved?.apiKey)
        assertTrue(s.state.value is SessionState.LoggedIn)

        respond(ok)
        api.ping() // uses the stored login now
        assertEquals("nds_annakey123456789abcd", server.takeRequest().url.queryParameter("apiKey"))
    }

    @Test
    fun `unknown or revoked key is reported and not saved`() = runTest {
        val s = newSession(); advanceUntilIdle()
        respond(invalidKey)
        assertEquals(LoginResult.WrongCredentials, s.login(serverUrl, "nds_nope"))
        assertNull(store.saved)
        assertEquals(SessionState.LoggedOut, s.state.value)
    }

    @Test
    fun `server without API keys says so`() = runTest {
        val s = newSession(); advanceUntilIdle()
        respond(missingUser) // what a server answers that only knows u + p / t + s
        assertEquals(LoginResult.KeysNotSupported, s.login(serverUrl, "nds_x"))
        respond(ok) // ok, but no tokenInfo: the server ignored the endpoint's meaning
        assertEquals(LoginResult.KeysNotSupported, s.login(serverUrl, "nds_x"))
        assertNull(store.saved)
    }

    @Test
    fun `HTML page means not a Subsonic server`() = runTest {
        val s = newSession(); advanceUntilIdle()
        respond("<html><body>Caddy works!</body></html>")
        assertEquals(LoginResult.NotSubsonic, s.login(serverUrl, "nds_x"))
    }

    @Test
    fun `404 means not a Subsonic server`() = runTest {
        val s = newSession(); advanceUntilIdle()
        respond("not found", code = 404)
        assertEquals(LoginResult.NotSubsonic, s.login(serverUrl, "nds_x"))
    }

    @Test
    fun `server that is down is unreachable`() = runTest {
        val s = newSession(); advanceUntilIdle()
        val url = serverUrl
        server.close()
        assertEquals(LoginResult.Unreachable, s.login(url, "nds_x"))
    }

    @Test
    fun `invalid address is rejected without a request`() = runTest {
        val s = newSession(); advanceUntilIdle()
        assertEquals(LoginResult.InvalidUrl, s.login("  ", "nds_x"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `logout clears the login`() = runTest {
        store.saved = ServerCredentials("https://music.example.com", "anna", "nds_annakey123456789abcd")
        val s = newSession(); advanceUntilIdle()
        s.logout()
        assertNull(store.saved)
        assertNull(s.current())
        assertEquals(SessionState.LoggedOut, s.state.value)
    }
}
