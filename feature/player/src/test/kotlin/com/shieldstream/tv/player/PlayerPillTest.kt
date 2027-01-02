package com.shieldstream.tv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPillTest {
    @Test
    fun `OK pauses in the credits unless next episode was highlighted`() {
        assertFalse(isPillSelected(PlayerPillKind.NEXT, focused = false, controlsVisible = false))
        assertFalse(isPillSelected(PlayerPillKind.NEXT, focused = false, controlsVisible = true))
        assertTrue(isPillSelected(PlayerPillKind.NEXT, focused = true, controlsVisible = true))
    }

    @Test
    fun `OK skips the intro directly only with the controls hidden`() {
        assertTrue(isPillSelected(PlayerPillKind.SKIP, focused = false, controlsVisible = false))
        assertFalse(isPillSelected(PlayerPillKind.SKIP, focused = false, controlsVisible = true))
        assertFalse(isPillSelected(null, focused = true, controlsVisible = false))
    }
}
