package dev.gruebling.navi.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.gruebling.navi.core.datastore.GetItStore
import dev.gruebling.navi.core.model.AlbumId
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.model.ReleaseType
import dev.gruebling.navi.core.model.ServerCredentials
import dev.gruebling.navi.core.model.deezerIdOf
import dev.gruebling.navi.core.network.CredentialsSource
import dev.gruebling.navi.core.network.GetItApi
import dev.gruebling.navi.core.network.SubsonicAuth
import dev.gruebling.navi.core.network.SubsonicClientFactory
import dev.gruebling.navi.core.network.SubsonicRequestInterceptor
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GetItRepositoryTest {
    private val server = MockWebServer()
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: GetItStore
    private lateinit var repo: GetItRepository

    @get:Rule val tmp = TemporaryFolder()

    private val creds = ServerCredentials("http://music.invalid", "sheet", "secret")

    private fun request(id: Int, deezer: Long, status: String, extra: String = "") =
        """{"id":$id,"deezer_id":$deezer,"title":"Club Kid","artist":"Shygirl","type":"ep","cover":"https://img/$deezer.jpg",
        "track_count":5,"requested_by":"sheet","status":"$status","done_tracks":2,"total_tracks":5,"error":null,"missing":[],
        "navidrome_album_id":null,"created":"2026-11-30T18:25:34+00:00","updated":"2026-11-30T18:25:34+00:00"$extra}"""

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recorded += request
                val body = when {
                    request.url.encodedPath == "/api/search" -> """{"results":[
                        {"deezer_id":1139718301,"title":"Club Kid","artist":"Shygirl","type":"ep","cover":"https://img/s.jpg",
                         "cover_big":"https://img/b.jpg","track_count":5,"explicit":false,"in_library":false,"navidrome_album_id":null,
                         "request":${request(1, 1139718301, "downloading")}},
                        {"deezer_id":806692801,"title":"A Matter of Time","artist":"Laufey","type":"album","track_count":14,
                         "in_library":true,"navidrome_album_id":"4iHS","request":null,"matched_track":"Clockwork","new_field":true}]}"""
                    request.method == "POST" && request.url.encodedPath == "/api/requests" -> request(2, 42, "queued")
                    request.method == "POST" -> request(1, 1139718301, "queued")
                    else -> """{"requests":[${request(1, 1139718301, "partial", ""","missing_x":0""").replace("\"missing\":[]", "\"missing\":[\"Crusades\"]").replace("\"navidrome_album_id\":null", "\"navidrome_album_id\":\"7jD\"")}]}"""
                }
                return MockResponse.Builder().body(body).build()
            }
        }
        server.start()
        val client = OkHttpClient.Builder().addInterceptor(SubsonicRequestInterceptor { CredentialsSource { creds } }).build()
        store = GetItStore(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("settings.preferences_pb").also { it.delete() } })
        repo = GetItRepository(GetItApi.create(client, SubsonicClientFactory.json), store, { creds }, scope)
    }

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
    }

    private suspend fun useTestServer() = store.setServerUrl(server.url("/").toString())

    @Test
    fun `search sends the Subsonic token auth and maps the results`() = runTest {
        useTestServer()
        val results = repo.search("club kid").getOrThrow()

        val call = recorded.single()
        assertEquals("/api/search", call.url.encodedPath)
        assertEquals("club kid", call.url.queryParameter("q"))
        assertEquals("sheet", call.url.queryParameter("u"))
        val salt = call.url.queryParameter("s")!!
        assertEquals(SubsonicAuth.token("secret", salt), call.url.queryParameter("t"))
        assertNull("no password on the wire", call.url.queryParameter("p"))

        val (ep, album) = results
        assertEquals(ReleaseType.Ep, ep.type)
        assertEquals("https://img/b.jpg", ep.coverUrlLarge)
        assertEquals(GetItStatus.Downloading, ep.request?.status)
        assertEquals(2, ep.request?.doneTracks)
        assertTrue(album.inLibrary)
        assertEquals(AlbumId("4iHS"), album.libraryAlbumId)
        assertEquals("Clockwork", album.matchedTrack)
    }

    @Test
    fun `request posts the deezer id and shows up in the list at once`() = runTest {
        useTestServer()
        val created = repo.request(42).getOrThrow()

        val post = recorded.single()
        assertEquals("POST", post.method)
        assertEquals("""{"deezer_id":42}""", post.body?.utf8())
        assertEquals(GetItStatus.Queued, created.status)
        assertTrue(created.status.isActive)
    }

    @Test
    fun `requests are polled while watched and keep their missing tracks`() = runTest {
        useTestServer()
        // The poller runs on real IO threads, so wait in real time, not runTest's virtual time.
        val list = withContext(Dispatchers.Default) { withTimeout(5_000) { repo.requests.first { it.isNotEmpty() } } }
        val r = list.single()
        assertEquals(GetItStatus.Partial, r.status)
        assertTrue(r.status.isInLibrary)
        assertEquals(listOf("Crusades"), r.missing)
        assertEquals(AlbumId("7jD"), r.libraryAlbumId)
        assertTrue(recorded.any { it.url.encodedPath == "/api/requests" && it.method == "GET" })
    }

    @Test
    fun `retry posts to the request's retry path`() = runTest {
        useTestServer()
        repo.retry(1).getOrThrow()
        assertEquals("/api/requests/1/retry", recorded.single().url.encodedPath)
    }

    @Test
    fun `a blank address turns the feature off without network calls`() = runTest {
        store.setServerUrl("")
        assertEquals(false, repo.enabled.first())
        assertEquals(emptyList<Any>(), repo.search("x").getOrThrow())
        assertTrue(repo.request(1).isFailure)
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun `release feed ids map to deezer ids`() {
        assertEquals(1139718301L, deezerIdOf("deezer:1139718301"))
        assertNull(deezerIdOf("spotify:abc"))
        assertNull(deezerIdOf("1139718301"))
    }
}
