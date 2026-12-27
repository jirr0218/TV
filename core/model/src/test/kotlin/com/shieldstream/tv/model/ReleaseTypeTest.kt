package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseTypeTest {
    private fun check(expected: ReleaseType, vararg names: String) =
        names.forEach { assertEquals(it, expected, ReleaseType.parse(it)) }

    @Test
    fun `reads the release type from the name`() {
        check(ReleaseType.REMUX, "Film.2020.1080p.BluRay.REMUX.AVC-GRP", "Film (2020) [BDRemux 1080p]", "Film BD-Remux")
        check(
            ReleaseType.BLURAY,
            "The Big Bang Theory (2007) - S03E02 - Title (1080p BluRay x265 RCVR).mkv",
            "Film.Blu-Ray.1080p", "Film [BDRip 1080p]", "Film BluRayRip", "Film.BD1080.x264",
        )
        check(ReleaseType.WEB_DL, "Show.S01E01.1080p.NF.WEB-DL.DDP5.1", "Show WEBDL 1080p", "Show.S01E01.1080p.WEB.H264-GRP", "Show 2160p WEB H265")
        check(ReleaseType.WEB_RIP, "Show.1080p.WEBRip.x265", "Film 1080p BluRay MicroHD", "Film.1080p.BRRip")
        check(ReleaseType.TV, "Show.S01E01.HDTV.x264", "Film.DVDRip.XviD")
        check(ReleaseType.CAM, "Film.2026.1080p.HDCAM", "Film.CAMRip", "Film TS-Screener")
    }

    @Test
    fun `titles are not mistaken for a release type`() {
        check(
            ReleaseType.UNKNOWN,
            "Charlotte's Web 1080p", "Big.Bang.S03E02.1080p.Spanish.English.AC3.2.81.GB.mkv", "Cam 2018 1080p", "Tetris 1080p",
        )
    }
}
