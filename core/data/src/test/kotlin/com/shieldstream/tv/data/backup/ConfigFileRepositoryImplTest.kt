package com.shieldstream.tv.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.data.repository.ProfileDataCleaner
import com.shieldstream.tv.data.repository.ProfileRepositoryImpl
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.strings.Texts
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConfigFileRepositoryImplTest {
    private lateinit var context: Context
    private lateinit var tokens: TokenStore
    private lateinit var profiles: ProfileRepositoryImpl
    private lateinit var backups: ConfigFileRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tokens = mockk(relaxed = true)
        every { tokens.getSecret(any()) } returns null
        val texts = mockk<Texts>()
        every { texts.get(any()) } returns "Principal"
        profiles = ProfileRepositoryImpl(context, ProfileDataCleaner(context, tokens), texts)
        backups = ConfigFileRepositoryImpl(context, profiles, tokens)
    }

    private fun entry(id: String) =
        BackupProfile(BackupProfileInfo(id, "Perfil $id"))

    private fun import(data: BackupData) = backups.import(BackupCodec.encode(data, ""), "")

    @Test
    fun `unused default profile makes room for five`() {
        val ids = listOf("a", "b", "c", "d", "e")
        import(BackupData(profiles = ids.map { entry(it) }))
        assertEquals(ids, profiles.profiles.value.map { it.id })
        assertEquals("a", profiles.active.value.id)
    }

    @Test
    fun `used default profile is kept`() {
        context.getSharedPreferences("my_list_default", Context.MODE_PRIVATE).edit().putLong("MOVIE_1", 1).commit()
        import(BackupData(profiles = listOf(entry("a"))))
        assertEquals(listOf(Profile.DEFAULT_ID, "a"), profiles.profiles.value.map { it.id })
    }
}
