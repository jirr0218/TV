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
}
