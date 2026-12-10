package dev.gruebling.navi.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.gruebling.navi.core.data.testing.inMemoryDatabase
import dev.gruebling.navi.core.database.NaviDatabase
import dev.gruebling.navi.core.datastore.ListeningStatsStore
import dev.gruebling.navi.core.model.ServerCredentials
import dev.gruebling.navi.core.network.PlayEventsApi
import dev.gruebling.navi.core.network.SubsonicClientFactory
import dev.gruebling.navi.core.network.model.PlayEventDto
import dev.gruebling.navi.core.network.model.PlaySourceDto
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayEventRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: NaviDatabase
    private lateinit var store: ListeningStatsStore
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private var status = 200
    private var login: ServerCredentials? = ServerCredentials("https://music.example", "sheet", "key1")
    private var now = 1_800_000_000_000L
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(now)
    }

    @Before
    fun setUp() = runTest {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return MockResponse.Builder().code(status).body("""{"accepted":1}""").build()
            }
        }
        server.start()
        db = inMemoryDatabase()
        store = ListeningStatsStore(PreferenceDataStoreFactory.create { tmp.newFile("stats.preferences_pb") })
        store.setSiteUrl(server.url("/").toString())
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private fun repo() = PlayEventRepository(
        PlayEventsApi.create(OkHttpClient(), SubsonicClientFactory.json),
        db.playbackDao(),
        store,
        { login },
        SubsonicClientFactory.json,
        clock,
    )

    private fun event(id: String) = PlayEventDto(
        id = id, songId = "s-$id", startedAt = 1, endedAt = 2, listenedMs = 3, durationMs = 4, startPosMs = 0,
        endPosMs = 3, end = "next", source = PlaySourceDto("album", "al"), shuffle = false, repeat = "off", seeks = 0,
        restarts = 0, scrobbled = false, app = null,
    )

    private fun sentIds(request: RecordedRequest): List<String> =
        Json.parseToJsonElement(request.body!!.utf8()).jsonObject["events"]!!.jsonArray
            .map { it.jsonObject["id"]!!.jsonPrimitive.content }

    @Test
    fun `first event goes out right away with the key, later ones wait for a batch`() = runTest {
        val repo = repo()
        repo.record(event("e1"))
        assertEquals(1, requests.size)
        val url = requests[0].url
        assertEquals("/api/events", url.encodedPath)
        assertEquals("key1", url.queryParameter("apiKey"))
        assertEquals(listOf("e1"), sentIds(requests[0]))

        repeat(PlayEventRepository.BATCH_TRIGGER - 1) { repo.record(event("w$it")) }
        assertEquals(1, requests.size) // waiting: under the trigger and inside the interval
        repo.record(event("last"))
        assertEquals(2, requests.size)
        assertEquals(PlayEventRepository.BATCH_TRIGGER, sentIds(requests[1]).size)
        assertEquals(0, db.playbackDao().pendingPlayEventCount("sheet"))
    }

    @Test
    fun `kept while the server is unreachable, sent later`() = runTest {
        status = 503
        val repo = repo()
        repo.record(event("e1"))
        assertEquals(1, db.playbackDao().pendingPlayEventCount("sheet"))
        status = 200
        now += PlayEventRepository.FLUSH_INTERVAL_MS
        repo.record(event("e2"))
        assertEquals(listOf("e1", "e2"), sentIds(requests.last()))
        assertEquals(0, db.playbackDao().pendingPlayEventCount("sheet"))
    }

    @Test
    fun `a batch the server refuses is dropped`() = runTest {
        status = 400
        repo().record(event("e1"))
        assertEquals(0, db.playbackDao().pendingPlayEventCount("sheet"))
    }

    @Test
    fun `events are only sent with their own account's key`() = runTest {
        status = 503
        val repo = repo()
        repo.record(event("mine"))
        login = ServerCredentials("https://music.example", "sopherle", "key2")
        status = 200
        repo.flush()
        assertEquals(1, db.playbackDao().pendingPlayEventCount("sheet"))
        login = ServerCredentials("https://music.example", "sheet", "key1")
        repo.flush()
        assertEquals(listOf("mine"), sentIds(requests.last()))
        assertEquals("key1", requests.last().url.queryParameter("apiKey"))
    }

    @Test
    fun `no stats site, nothing is sent`() = runTest {
        store.setSiteUrl("")
        repo().record(event("e1"))
        assertEquals(0, requests.size)
        assertEquals(1, db.playbackDao().pendingPlayEventCount("sheet"))
    }
}
