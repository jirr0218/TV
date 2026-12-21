package com.shieldstream.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExchangeRateClientTest {
    @Test
    fun `reads the euro rate from the json`() {
        val json = """{"amount":1.0,"base":"USD","date":"2026-12-21","rates":{"EUR":0.8512}}"""
        assertEquals(0.8512, ExchangeRateClient.parseRate(json)!!, 0.00001)
    }

    @Test
    fun `a missing or absurd rate gives null`() {
        assertNull(ExchangeRateClient.parseRate("""{"rates":{}}"""))
        assertNull(ExchangeRateClient.parseRate("""{"rates":{"EUR":0}}"""))
        assertNull(ExchangeRateClient.parseRate(""))
    }
}
