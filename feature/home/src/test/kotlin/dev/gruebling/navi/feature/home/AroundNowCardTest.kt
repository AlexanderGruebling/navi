package dev.gruebling.navi.feature.home

import dev.gruebling.navi.core.model.AroundItem
import dev.gruebling.navi.core.model.AroundSlot
import dev.gruebling.navi.core.model.AroundTarget
import dev.gruebling.navi.core.model.ArtistId
import dev.gruebling.navi.core.model.DayPart
import dev.gruebling.navi.core.model.ListeningStats
import dev.gruebling.navi.core.model.PlaylistId
import dev.gruebling.navi.core.model.WeekSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AroundNowCardTest {
    private val tuesdayEvening = WeekSlot(2, DayPart.Evening)
    private val wd = PlaylistId("wd")

    private fun item(target: AroundTarget, name: String) =
        AroundItem(target, name, hits = 3, weeks = 5, pattern = listOf(false, false, true, true, true),
            habit = true, lastWeek = true, goTo = false)

    private fun stats(vararg slots: AroundSlot) = ListeningStats("sheet", "", emptyList(), null, aroundNow = slots.toList())

    @Test
    fun `picks the current slot and resolves covers`() {
        val pick = item(AroundTarget.OfPlaylist(wd, 25), "Weekly Discovery")
        val also = item(AroundTarget.OfArtist(ArtistId("bib"), "bis einer weint", emptyList()), "BIBIZA")
        val card = aroundNowCard(
            stats(
                AroundSlot(WeekSlot(2, DayPart.Afternoon), item(AroundTarget.OfPlaylist(PlaylistId("fm4"), 40), "FM4"), emptyList()),
                AroundSlot(tuesdayEvening, pick, listOf(also)),
            ),
            tuesdayEvening,
            mapOf(wd to "pl-wd"),
        )!!
        assertEquals("Weekly Discovery", card.pick.item.name)
        assertEquals("pl-wd", card.pick.coverArtId)
        assertEquals(listOf("ar-bib"), card.also.map { it.coverArtId })
    }

    @Test
    fun `no pick, no slot or no stats hides the card`() {
        assertNull(aroundNowCard(stats(AroundSlot(tuesdayEvening, null, emptyList())), tuesdayEvening, emptyMap()))
        assertNull(aroundNowCard(stats(), tuesdayEvening, emptyMap()))
        assertNull(aroundNowCard(null, tuesdayEvening, emptyMap()))
    }
}
