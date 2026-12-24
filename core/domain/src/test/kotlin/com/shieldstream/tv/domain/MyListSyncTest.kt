package com.shieldstream.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MyListSyncTest {
    @Test
    fun `a started show stays although Trakt drops it from the watchlist`() {
        val removed = MyListSync.removedRemotely(
            localKeys = setOf("TV_1", "TV_10", "MOVIE_1", "TV_3"),
            previousRemoteKeys = setOf("TV_1", "TV_10", "MOVIE_1"),
            remoteKeys = emptySet(),
            startedProgressKeys = setOf("tv:1:1:1", "movie:1"),
        )

        // TV_1 está empezada y TV_3 nunca llegó a Trakt: se quedan. Lo demás se quitó en Trakt.
        assertEquals(listOf("TV_10", "MOVIE_1"), removed)
    }

    @Test
    fun `the last pending change of a title wins`() {
        val pending = PendingListChanges().record("TV_1", added = true).record("MOVIE_2", added = true).record("TV_1", added = false)

        assertEquals(setOf("MOVIE_2"), pending.added)
        assertEquals(setOf("TV_1"), pending.removed)
    }

    @Test
    fun `confirming keeps a newer opposite change`() {
        val sent = PendingListChanges().record("TV_1", added = true)
        val changedMeanwhile = sent.record("TV_1", added = false)

        assertEquals(emptySet<String>(), sent.confirm(setOf("TV_1"), added = true).raw)
        assertEquals(setOf("TV_1"), changedMeanwhile.confirm(setOf("TV_1"), added = true).removed)
    }

    @Test
    fun `only episodes with a later date are upcoming`() {
        fun episode(date: String?) = com.shieldstream.tv.model.Episode(1, 1, "", "", null, null, date)

        assertEquals(true, NewEpisodes.isUpcoming(episode("2026-12-23"), "2026-12-22"))
        assertEquals(false, NewEpisodes.isUpcoming(episode("2026-12-22"), "2026-12-22"))
        assertEquals(false, NewEpisodes.isUpcoming(episode(null), "2026-12-22"))
    }
}
