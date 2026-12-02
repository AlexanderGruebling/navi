package dev.gruebling.navi.core.network

import dev.gruebling.navi.core.model.ServerCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SubsonicUrlsTest {
    private val creds = ServerCredentials("https://example.com", "anna", "nds_sesame1234567890abcd")

    @Test
    fun `adds the API key and nothing else that names the user`() {
        val url = SubsonicUrls.build(creds, listOf("rest", "ping"))
        assertEquals("/rest/ping", url.encodedPath)
        assertEquals("nds_sesame1234567890abcd", url.queryParameter("apiKey"))
        // The server rejects a key next to any of these (error 43).
        listOf("u", "p", "t", "s", "jwt").forEach { assertEquals(it, null, url.queryParameter(it)) }
        assertEquals(SubsonicAuth.API_VERSION, url.queryParameter("v"))
        assertEquals(SubsonicAuth.CLIENT_NAME, url.queryParameter("c"))
        assertEquals("json", url.queryParameter("f"))
    }

    @Test
    fun `keeps a path prefix of the server`() {
        val prefixed = creds.copy(serverUrl = "https://example.com/navidrome")
        assertEquals("/navidrome/rest/ping", SubsonicUrls.build(prefixed, listOf("rest", "ping")).encodedPath)
    }

    @Test
    fun `cover sizes round up to fixed buckets`() {
        assertEquals(150, SubsonicUrls.coverSizeFor(48))
        assertEquals(300, SubsonicUrls.coverSizeFor(151))
        assertEquals(600, SubsonicUrls.coverSizeFor(600))
        assertEquals(1200, SubsonicUrls.coverSizeFor(5000))
        assertEquals("600", SubsonicUrls.coverArtUrl(creds, "al-1", 420).queryParameter("size"))
    }

    @Test
    fun `cache keys are stable and contain no auth`() {
        assertEquals(SubsonicUrls.coverArtCacheKey("al-1", 420), SubsonicUrls.coverArtCacheKey("al-1", 500))
        assertFalse(SubsonicUrls.coverArtCacheKey("al-1", 420).contains("sesame"))
        assertEquals("stream:s1:320:mp3", SubsonicUrls.streamCacheKey("s1", 320, "mp3"))
        assertEquals("stream:s1:0:raw", SubsonicUrls.streamCacheKey("s1"))
    }

    @Test
    fun `time offset is sent only when set and gets its own cache key`() {
        val from = SubsonicUrls.streamUrl(creds, "s1", 128, "opus", timeOffsetSec = 60)
        assertEquals("60", from.queryParameter("timeOffset"))
        assertEquals("opus", from.queryParameter("format"))
        assertFalse("timeOffset" in SubsonicUrls.streamUrl(creds, "s1", 128, "opus").queryParameterNames)
        assertFalse("format" in SubsonicUrls.streamUrl(creds, "s1").queryParameterNames)
        assertEquals("stream:s1:128:opus@60", SubsonicUrls.streamCacheKey("s1", 128, "opus", 60))
        assertEquals("stream:s1:128:opus", SubsonicUrls.streamCacheKey("s1", 128, "opus", 0))
    }
}
