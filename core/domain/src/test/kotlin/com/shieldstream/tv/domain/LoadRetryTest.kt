package com.shieldstream.tv.domain

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadRetryTest {
    @Test
    fun `incomplete loads are retried until they are complete`() = runBlocking {
        var calls = 0
        val shown = flowOf("q").mapLatestRetrying(listOf(1L, 1L, 1L)) {
            calls++
            LoadAttempt(calls, incomplete = calls < 3)
        }.toList()

        assertEquals(listOf(1, 2, 3), shown)
    }

    @Test
    fun `retries stop at the limit`() = runBlocking {
        var calls = 0
        flowOf("q").mapLatestRetrying(listOf(1L, 1L)) { LoadAttempt(++calls, incomplete = true) }.toList()

        assertEquals(3, calls)
    }
}
