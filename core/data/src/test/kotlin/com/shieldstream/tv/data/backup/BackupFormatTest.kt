package com.shieldstream.tv.data.backup

import com.shieldstream.tv.domain.BackupError
import com.shieldstream.tv.domain.BackupException
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitleColor
import com.shieldstream.tv.model.SubtitleFont
import com.shieldstream.tv.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupFormatTest {
    private val data = BackupData(
        hasKeys = true,
        source = "tv",
        settings = BackupSettings(tmdbKey = "tmdb-secret"),
        profiles = listOf(BackupProfile(BackupProfileInfo("default", "Salón"))),
    )

    private fun error(block: () -> Unit) = assertThrows(BackupException::class.java) { block() }.error

    @Test
    fun `round trip with and without password`() {
        val secret = BackupCodec.encode(data, "contraseña")
        assertFalse(secret.contains("tmdb-secret") || secret.contains("Salón"))
        assertEquals(data, BackupCodec.decode(secret, "contraseña"))
        assertEquals(data, BackupCodec.decode(BackupCodec.encode(data, ""), ""))
    }

    @Test
    fun `errors are reported by kind`() {
        val secret = BackupCodec.encode(data, "secreto1")
        assertEquals(BackupError.NEEDS_PASSWORD, error { BackupCodec.decode(secret, "") })
        assertEquals(BackupError.WRONG_PASSWORD, error { BackupCodec.decode(secret, "otra-cosa") })
        assertEquals(BackupError.SHORT_PASSWORD, error { BackupCodec.encode(data, "123") })
        assertEquals(BackupError.NOT_A_BACKUP, error { BackupCodec.decode("{}", "") })
        val evil = BackupCodec.encode(data, "").replace("\"default\"", "\"../x\"")
        assertEquals(BackupError.DAMAGED, error { BackupCodec.decode(evil, "") })
    }

    @Test
    fun `progress goes both ways`() {
        val episode = WatchProgress(60_000, 1_200_000, 5)
        val saved = ProgressMapping.toBackup("tv:42:1:3", episode)!!
        assertEquals("TV", saved.item.type)
        assertEquals("tv:42:1:3" to episode, ProgressMapping.fromBackup(saved))
        val marked = ProgressMapping.fromBackup(BackupProgress(BackupItem("7", "MOVIE"), finished = true))!!
        assertTrue(marked.second.isWatched)
    }

    @Test
    fun `subtitle style survives the windows numbering`() {
        val look = SubtitleAppearance(
            sizePercent = 125, textColor = SubtitleColor.CYAN, backgroundColor = SubtitleColor.SHADE,
            outlineColor = SubtitleColor.TRANSPARENT, font = SubtitleFont.CONDENSED,
        )
        val back = look.toBackup().toAppearance()
        assertEquals(look.copy(edge = back.edge), back)
    }
}
