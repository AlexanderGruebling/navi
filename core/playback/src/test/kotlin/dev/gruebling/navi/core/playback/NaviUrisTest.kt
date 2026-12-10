package dev.gruebling.navi.core.playback

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NaviUrisTest {
    @Test
    fun `cover URIs give back their id and size`() {
        assertEquals("al-1" to 300, NaviUris.coverOf(NaviUris.cover("al-1", 300)))
    }

    @Test
    fun `a cover URI without size uses the artwork size`() {
        assertEquals("al-1" to MediaItems.ARTWORK_SIZE, NaviUris.coverOf(Uri.parse("navi://cover/al-1")))
    }

    @Test
    fun `other URIs are not covers`() {
        assertNull(NaviUris.coverOf(NaviUris.stream("song-1")))
        assertNull(NaviUris.coverOf(Uri.parse("https://example.com/cover/al-1")))
    }
}
