package dev.gruebling.navi.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.gruebling.navi.core.data.testing.FakeClock
import dev.gruebling.navi.core.data.testing.FakeSubsonicServer
import dev.gruebling.navi.core.data.testing.FakeSubsonicServer.Companion.ok
import dev.gruebling.navi.core.data.testing.FakeSubsonicServer.Companion.song
import dev.gruebling.navi.core.data.testing.inMemoryDatabase
import dev.gruebling.navi.core.database.NaviDatabase
import dev.gruebling.navi.core.datastore.ListeningStatsStore
import dev.gruebling.navi.core.model.AroundTarget
import dev.gruebling.navi.core.model.ArtistId
import dev.gruebling.navi.core.model.DayPart
import dev.gruebling.navi.core.model.JourneyShape
import dev.gruebling.navi.core.model.JourneySource
import dev.gruebling.navi.core.model.MilestoneKind
import dev.gruebling.navi.core.model.PlaylistId
import dev.gruebling.navi.core.model.ServerCredentials
import dev.gruebling.navi.core.model.SongId
import dev.gruebling.navi.core.model.StatsPeriodKind
import dev.gruebling.navi.core.model.WeekSlot
import dev.gruebling.navi.core.network.ListeningStatsApi
import dev.gruebling.navi.core.network.SubsonicClientFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.time.LocalDate
import kotlin.time.Duration.Companion.minutes
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListeningStatsRepositoryTest {
    private val server = FakeSubsonicServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: NaviDatabase
    private lateinit var store: ListeningStatsStore
    private lateinit var repo: ListeningStatsRepository

    @get:Rule val tmp = TemporaryFolder()

    private var user = "sheet"
    private val clock = FakeClock()

    private val artistsJson = """{"version":1,"user":"sheet","history_start":"2026-04-24","artists":{
        "ar1":{"name":"BIBIZA","plays":101,"minutes":263,
          "first":{"date":"2026-07-04","song_id":"s9","title":"Guten Morgen","album":"Wiener Schickeria","album_id":"al1",
                   "added":"2026-07-03","source":"library"},
          "event":{"kind":"getit","album":"bis einer weint","album_id":"al2","date":"2026-12-08"},
          "week_start":"2026-06-29","weeks":[9,0,6,35,39],"shape":"recent_binge","last":"2026-12-08",
          "rank_month":1,"rank_year":1,"songs_heard":53,"songs_total":58,"loved":7,
          "top_songs":[{"id":"s1","title":"Du Erinnerst Mich An Mich","album":"x","album_id":"al3","plays":8}],"future":1,
          "milestones":[{"id":"artist_plays-BIBIZA-100-2026-12-08","kind":"artist_plays","value":100,"at":"2026-12-08T18:53",
                         "song":{"id":"s7","title":"nirgendwo dazwischen"},"days":157},
                        {"id":"x","kind":"newer_kind","value":1,"at":"2026-12-01T10:00"},
                        {"id":"comeback-BIBIZA-95-2026-10-27","kind":"comeback","value":95,"at":"2026-10-27T21:31"}]},
        "ar2":{"name":"BEN plg","plays":4,"first":{"date":"2026-11-24","song_id":"s5","source":"weekly_discovery",
          "week":"2026-11-24"},"week_start":"2026-11-23","weeks":[3,1,0],"shape":null,"last":"2026-11-30","rank_month":null},
        "broken":{"name":"x","plays":1,"first":{"date":"not a date","song_id":"s"},"week_start":"","last":""}
      }}"""

    private val statsJson = """{"version":1,"user":"sheet","generated":"2026-11-30T20:48","wrapped":"2026/","future":1,
        "periods":[
          {"key":"month","from":"2026-11-01","to":"2026-11-30","plays":541,"minutes":1675,"songs":213,"artists":90,
           "active_days":24,"hours":[0,0,0,0,0,0,0,0,0,0,5,1,0,0,0,0,0,0,0,0,9,2,0,0],
           "week_hours":[[0,0,0,0,0,0,0,0,0,0,5],[],[0,0,0,0,0,0,0,0,0,0,0,1,0,0,0,0,0,0,0,0,9,2]],
           "top_songs":[{"id":"s2","title":"gay allegations","artist":"OK MICKEY","album":"x","album_id":"a2","plays":14,"minutes":28,"path":"p"},
                        {"id":"s1","title":"blue","artist":"girl in red","album":"y","album_id":null,"plays":12,"minutes":40}],
           "top_artists":[{"id":"ar9","name":"Frank Sinatra","plays":57,"minutes":160,"songs":30,"top_song":"My Way"},
                          {"id":null,"name":"Unknown","plays":1}]},
          {"key":"week","plays":3},
          {"key":"year","from":"2026-01-01","to":"2026-11-30","plays":954,"minutes":2989,"hours":[1,2]}
        ],
        "around_now":{"window_weeks":10,"go_to":{"kind":"playlist","name":"FM4 Charts","id":"pl4"},"slots":[
          {"day":1,"part":"evening","weeks":5,
           "pick":{"kind":"playlist","id":"plw","name":"Weekly Discovery","hits":3,"weeks":5,"pattern":[0,0,1,1,1],
                   "plays":32,"habit":true,"last_week":true,"go_to":false,"songs":25},
           "also":[{"kind":"artist","id":"arb","name":"BIBIZA","hits":2,"weeks":5,"pattern":[0,1,0,0,1],"habit":true,
                    "album":"bis einer weint","song_ids":["s1","s2"]},
                   {"kind":"album","id":"x"}]},
          {"day":9,"part":"evening","pick":null},
          {"day":2,"part":"night","pick":null}
        ]}}"""

    @Before
    fun setUp() {
        db = inMemoryDatabase()
        server.on("sheet.json", statsJson)
        server.on("getSong") { url -> ok("\"song\":${song(url.queryParameter("id")!!)}") }
        store = ListeningStatsStore(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb").also { it.delete() } })
        repo = ListeningStatsRepository(
            ListeningStatsApi.create(OkHttpClient(), SubsonicClientFactory.json),
            server.api,
            db.songDao(),
            store,
            { ServerCredentials("http://music.invalid", user, "pw") },
            clock,
        )
    }

    @After
    fun tearDown() {
        server.close()
        db.close()
        scope.cancel()
    }

    /** The fake server answers by the last path segment, so the stats file lives next to the Subsonic API. */
    private val statsBase: String by lazy { server.baseUrl() }

    @Test
    fun `refresh loads the user's file and maps periods`() = runTest {
        store.setSiteUrl("$statsBase/")
        val stats = repo.refresh().getOrThrow()

        assertEquals("/app/sheet.json", server.requests.single().encodedPath)
        assertEquals(listOf(StatsPeriodKind.Month, StatsPeriodKind.Year), stats.periods.map { it.kind })
        val month = stats.period(StatsPeriodKind.Month)!!
        assertEquals(541, month.plays)
        assertEquals(24, month.activeDays)
        assertEquals(listOf(SongId("s2"), SongId("s1")), month.topSongs.map { it.id })
        assertNull(month.topSongs[1].albumId)
        assertEquals(ArtistId("ar9"), month.topArtists[0].id)
        assertNull(month.topArtists[1].id)
        assertEquals(20, month.peakHour)
        // Short hour lists are padded to 24.
        assertEquals(24, stats.period(StatsPeriodKind.Year)!!.hours.size)
        // Weekday grid: padded to 7 x 24, busiest slot Wednesday 20:00; none for the year (older server).
        assertEquals(List(7) { 24 }, month.weekHours!!.map { it.size })
        assertEquals(5, month.weekHours!![0][10])
        assertEquals(2 to 20, month.peakSlot)
        assertNull(stats.period(StatsPeriodKind.Year)!!.weekHours)
        assertNull(stats.period(StatsPeriodKind.Year)!!.peakSlot)
        assertEquals("$statsBase/2026/", stats.wrappedUrl)
        assertEquals(stats, repo.stats.value)
    }

    @Test
    fun `around now maps slots and skips what it doesn't know`() = runTest {
        store.setSiteUrl(statsBase)
        val around = repo.refresh().getOrThrow().aroundNow

        assertEquals(listOf(WeekSlot(2, DayPart.Evening)), around.map { it.slot })
        val pick = around.single().pick!!
        assertEquals(AroundTarget.OfPlaylist(PlaylistId("plw"), 25), pick.target)
        assertEquals(listOf(false, false, true, true, true), pick.pattern)
        assertTrue(pick.habit && pick.lastWeek)
        val artist = around.single().also.single()
        assertEquals(AroundTarget.OfArtist(ArtistId("arb"), "bis einer weint", listOf(SongId("s1"), SongId("s2"))), artist.target)
        assertFalse(artist.lastWeek)
    }

    @Test
    fun `user names are encoded in the path`() = runTest {
        user = "so phie"
        server.on("so phie.json", statsJson)
        store.setSiteUrl(statsBase)
        repo.refresh()
        assertEquals("/app/so%20phie.json", server.requests.last().encodedPath)
    }

    @Test
    fun `songs keep the stats order and come from the cache when possible`() = runTest {
        store.setSiteUrl(statsBase)
        repo.songs(listOf(SongId("s1"))).getOrThrow()
        assertEquals(1, server.requestsTo("getSong").size)

        val songs = repo.songs(listOf(SongId("s2"), SongId("s1"), SongId("s2"))).getOrThrow()
        assertEquals(listOf("s2", "s1"), songs.map { it.id.value })
        // s1 was cached by the first call.
        assertEquals(listOf("s1", "s2"), server.requestsTo("getSong").map { it.queryParameter("id") })
    }

    @Test
    fun `blank address turns the feature off`() = runTest {
        store.setSiteUrl(" ")
        assertFalse(repo.enabled.first())
        assertTrue(repo.refresh().isFailure)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `logout forgets the stats`() = runTest {
        store.setSiteUrl(statsBase)
        repo.refresh().getOrThrow()
        repo.clear()
        assertNull(repo.stats.value)
    }

    @Test
    fun discoveryScorecardIsMapped() = runTest {
        server.on("sheet.json", """{"version":1,"user":"sheet","generated":"2026-12-08T12:07","periods":[],
            "discovery":{"keep_after_days":7,"final_after_days":28,"already_in_library":0,"new_field":true,
              "sources":[{"source":"lastfm","weeks":1,"songs":25,"kept":4,"tried":20,"skipped":1,"pending_weeks":2,"hit_rate":0.16},
                         {"source":"deezer","weeks":0,"songs":0,"kept":0,"pending_weeks":1,"hit_rate":null}],
              "weeks":[{"week":"2026-12-08","source":"deezer","final":false,"typical_plays":0,"songs":25,"kept":0,"tried":0,"skipped":25,"hit_rate":0.0},
                       {"week":"2026-11-17","source":"lastfm","final":true,"songs":25,"kept":4,"tried":20,"skipped":1}],
              "seeds":[],
              "keepers":[{"id":"k1","title":"BESITO","artist":"Judeline","album":"x","album_id":"al1","path":"p","week":"2026-11-24",
                          "source":"lastfm","plays":3,"plays_in_week":3,"plays_after_week":0,"loved":false,"why":["repeat"],
                          "seed_artist":null,"via":null}]}}""")

        store.setSiteUrl(statsBase)
        val d = repo.refresh().getOrThrow().discovery!!

        assertEquals(28, d.finalAfterDays)
        assertEquals(listOf("lastfm", "deezer"), d.sources.map { it.source })
        assertEquals(0.16, d.sources[0].hitRate!!, 1e-9)
        assertNull(d.sources[1].hitRate)
        assertEquals(listOf("2026-12-08", "2026-11-17"), d.weeks.map { it.week })
        assertFalse(d.weeks[0].final)
        assertEquals(25, d.weeks[0].skipped)
        val keeper = d.keepers.single()
        assertEquals(SongId("k1"), keeper.song.id)
        assertEquals("Judeline", keeper.song.artist)
        assertEquals(listOf("repeat"), keeper.why)
    }

    @Test
    fun noDiscoveryWithoutWeeks() = runTest {
        store.setSiteUrl(statsBase)
        assertNull(repo.refresh().getOrThrow().discovery)  // older server: no "discovery" key
        server.on("sheet.json", """{"user":"sheet","periods":[],"discovery":{"sources":[],"weeks":[],"keepers":[]}}""")
        assertNull(repo.refresh().getOrThrow().discovery)
    }

    @Test
    fun journeysAreMappedAndCached() = runTest {
        store.setSiteUrl(statsBase)
        server.on("sheet-artists.json", artistsJson)
        val bibiza = repo.journey(ArtistId("ar1")).getOrThrow()!!
        assertEquals(JourneySource.Library, bibiza.start.source)
        assertEquals(LocalDate.of(2026, 7, 4), bibiza.start.date)
        assertEquals("bis einer weint", bibiza.event!!.album)
        assertEquals(JourneyShape.RecentBinge, bibiza.shape)
        assertEquals(listOf(9, 0, 6, 35, 39), bibiza.weeks)
        // Unknown kinds are skipped; the strip marks the weeks of the other two (week_start 2026-06-29).
        assertEquals(listOf(MilestoneKind.ArtistPlays, MilestoneKind.Comeback), bibiza.milestones.map { it.kind })
        assertEquals(setOf(17), bibiza.copy(weeks = List(24) { 0 }).milestoneWeeks - setOf(23))
        assertTrue(bibiza.hasStory)
        val ben = repo.journey(ArtistId("ar2")).getOrThrow()!!
        assertEquals(JourneySource.WeeklyDiscovery, ben.start.source)
        assertEquals(LocalDate.of(2026, 11, 24), ben.start.week)
        assertNull(ben.shape)
        assertNull(ben.rankMonth)
        assertFalse(ben.hasStory)
        // A broken entry is dropped, an artist never played has no journey.
        assertNull(repo.journey(ArtistId("broken")).getOrThrow())
        assertNull(repo.journey(ArtistId("nobody")).getOrThrow())
        // One download for all of that.
        assertEquals(1, server.requestsTo("sheet-artists.json").size)
    }

    @Test
    fun staleJourneysAreRefetchedAndAFailureKeepsTheOldOnes() = runTest {
        store.setSiteUrl(statsBase)
        server.on("sheet-artists.json", artistsJson)
        repo.journey(ArtistId("ar1")).getOrThrow()
        clock.now += 31.minutes
        server.on("sheet-artists.json", "not json")
        assertEquals(101, repo.journey(ArtistId("ar1")).getOrThrow()!!.plays)
        assertEquals(2, server.requestsTo("sheet-artists.json").size)
    }

    @Test
    fun journeysFollowTheAccount() = runTest {
        store.setSiteUrl(statsBase)
        server.on("sheet-artists.json", artistsJson)
        repo.journey(ArtistId("ar1")).getOrThrow()
        user = "sopherle"
        // sheet's journeys must not show up for the next account.
        assertNull(repo.journey(ArtistId("ar1")).getOrNull())
    }

    @Test
    fun rediscoverAndMomentsAreMappedAndDismissalsFollowTheAccount() = runTest {
        store.setSiteUrl(statsBase)
        server.on("sheet.json", """{"user":"sheet","periods":[],
          "rediscover":{"playlist":"Rediscover","quiet_days":30,"artists":2,
            "songs":[{"id":"s1","title":"Geyser","artist":"Mitski","album":"Be the Cowboy","plays":4,"last":"2026-10-29",
                      "quiet_days":40,"era":"2026-05"}],
            "eras":[{"month":"2026-05","artists":[{"id":"arm","name":"Mitski"},{"id":null,"name":"Someone"}],"songs":1,
                     "quiet_min":40,"quiet_max":40}]},
          "moments":[{"id":"m1","kind":"artist_plays","value":100,"at":"2026-12-08T18:53","artist":{"id":"arb","name":"BIBIZA"},
                      "first":{"date":"2026-07-04","title":"Guten Morgen","song_id":"s9"},"days":157,
                      "week_start":"2026-06-29","weeks":[9,0,6],"weeks_offset":2,"song_ids":["s7","s1"]},
                     {"id":"m2","kind":"total","value":1000,"at":"2026-12-02T13:17","song":{"id":"s3","title":"Landwehrkanal"}},
                     {"id":"m3","kind":"comeback","value":110,"at":"broken"}]}""")
        val stats = repo.refresh().getOrThrow()
        val r = stats.rediscover!!
        assertEquals(java.time.YearMonth.of(2026, 5), r.songs.single().era)
        assertEquals(listOf(ArtistId("arm"), null), r.eras.single().artists.map { it.id })
        assertFalse(r.worthShowing)
        assertEquals(listOf("m1", "m2"), stats.moments.map { it.id })
        val m1 = stats.moments.first()
        assertEquals(LocalDate.of(2026, 7, 13), m1.weekStart)
        assertEquals("Guten Morgen", m1.firstTitle)
        assertEquals(listOf(SongId("s7"), SongId("s1")), m1.songIds)

        repo.dismissMoment("m1")
        assertEquals(setOf("m1"), repo.dismissedMoments.first())
        user = "sopherle"
        assertEquals(emptySet<String>(), repo.dismissedMoments.first())
    }
}
