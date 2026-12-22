package com.shieldstream.tv.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchCompletionTest {
    private val hour = 3_600_000L

    @Test
    fun `leaving during marked credits is finished`() {
        val segments = SkipSegments(outro = TimeRange(3_200_000, hour))
        assertFalse(WatchCompletion.isFinished(3_199_000, hour, segments))
        assertTrue(WatchCompletion.isFinished(3_200_000, hour, segments))
    }

    @Test
    fun `credits marked too early are ignored`() {
        assertFalse(WatchCompletion.isFinished(2_500_000, hour, SkipSegments(outro = TimeRange(2_000_000, hour))))
    }

    @Test
    fun `without marks only the last two minutes count and never in short videos`() {
        val twenty = 20 * 60_000L
        assertFalse(WatchCompletion.isFinished(twenty - 121_000, twenty, SkipSegments.NONE))
        assertTrue(WatchCompletion.isFinished(twenty - 120_000, twenty, SkipSegments.NONE))
        assertFalse(WatchCompletion.isFinished(200_000, 300_000, SkipSegments.NONE))
        assertFalse(WatchCompletion.isFinished(10_000, 0, SkipSegments.NONE))
    }
}
