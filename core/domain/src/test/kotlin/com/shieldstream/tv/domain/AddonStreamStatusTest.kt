package com.shieldstream.tv.domain

import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.HdrType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonStreamStatusTest {
    @Test
    fun `ready marks are read wherever the addon puts them`() {
        assertTrue(AddonStreamStatus.isReady("[RD+] Addon 4K", "", isTorrent = true))
        assertTrue(AddonStreamStatus.isReady("[TB⚡] Comet 1080p", "", isTorrent = true))
        assertTrue(AddonStreamStatus.isReady("Addon 4K", "⚡ Ready 20 GB", isTorrent = true))
        assertTrue(AddonStreamStatus.isReady("Addon 4K", "Movie.2160p.mkv", isTorrent = false))
    }

    @Test
    fun `sources that must be downloaded first are not ready`() {
        assertFalse(AddonStreamStatus.isReady("[RD download] Addon 4K", "", isTorrent = false))
        assertFalse(AddonStreamStatus.isReady("[TB⬇️] Comet", "", isTorrent = true))
        assertFalse(AddonStreamStatus.isReady("Addon", "⏳ uncached", isTorrent = false))
        assertFalse(AddonStreamStatus.isReady("Addon 4K", "Movie.2160p.mkv", isTorrent = true))
    }

    @Test
    fun `dolby audio is not mistaken for dolby vision`() {
        assertEquals(HdrType.HDR10, HdrType.fromName("Movie.2160p.HDR.Dolby.Atmos.TrueHD"))
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.1080p.Dolby Digital Plus"))
        for (name in listOf("Movie.2160p.DV.HDR", "Movie.2160p.DoVi", "Movie 2160p Dolby Vision", "Movie_2160p_DV_HEVC", "Dolby.Vision")) {
            assertEquals(name, HdrType.DOLBY_VISION, HdrType.fromName(name))
        }
    }

    @Test
    fun `better audio ranks higher`() {
        val ranks = listOf("AAC 2.0", "AC3 5.1", "DDP5.1", "DDP5.1.Atmos", "DTS-HD.MA.5.1", "TrueHD.7.1.Atmos")
            .map { AudioCodec.qualityRank(AudioCodec.parse(it)) }

        assertEquals(listOf(0, 1, 2, 3, 4, 5), ranks)
    }
}
