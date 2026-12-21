package com.shieldstream.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CinemetaClientTest {
    @Test
    fun `reads the IMDb rating from the meta json`() {
        val json = """{"meta":{"id":"tt0111161","imdbRating":"9.3","name":"Cadena perpetua"}}"""
        assertEquals(9.3f, CinemetaClient.parseRating(json)!!, 0.001f)
    }

    @Test
    fun `a title without rating gives null`() {
        assertNull(CinemetaClient.parseRating("""{"meta":{"id":"tt0000001","name":"Sin nota"}}"""))
        assertNull(CinemetaClient.parseRating("""{"meta":{"imdbRating":"0"}}"""))
        assertNull(CinemetaClient.parseRating("""{"meta":{"imdbRating":"abc"}}"""))
        assertNull(CinemetaClient.parseRating(""))
    }
}
