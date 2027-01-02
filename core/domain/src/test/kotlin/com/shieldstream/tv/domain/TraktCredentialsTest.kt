package com.shieldstream.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraktCredentialsTest {
    private var own: String? = null
    private val credentials = TraktCredentials("bambi", "secret", "https://bambi.test", ownClientId = { own })

    @Test
    fun `without an own app the built-in one is used`() {
        own = "  "
        assertEquals("bambi", credentials.clientId)
        assertEquals("secret", credentials.clientSecret)
        assertEquals("https://bambi.test", credentials.redirectUri)
        assertTrue(credentials.owns(""))
        assertTrue(credentials.owns("bambi"))
    }

    @Test
    fun `an own app replaces id and redirect and never sends the built-in secret`() {
        own = " mine "
        assertEquals("mine", credentials.clientId)
        assertEquals("", credentials.clientSecret)
        assertEquals(TraktCredentials.OUT_OF_BAND, credentials.redirectUri)
        assertTrue(credentials.owns("mine"))
        assertFalse(credentials.owns(""))
        assertFalse(credentials.owns("bambi"))
    }

    @Test
    fun `an own app is enough when the build has none`() {
        own = "mine"
        assertTrue(TraktCredentials("", ownClientId = { own }).isConfigured)
        assertFalse(TraktCredentials("").isConfigured)
    }
}
