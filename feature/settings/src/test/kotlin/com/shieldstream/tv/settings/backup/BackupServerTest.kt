package com.shieldstream.tv.settings.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.domain.BackupError
import com.shieldstream.tv.domain.BackupException
import com.shieldstream.tv.domain.BackupRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupServerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val backups = mockk<BackupRepository>()
    private val server = BackupServer(context, backups)
    private val client = OkHttpClient()

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun `html page is public while api endpoints require the QR bearer token`() {
        val connection = server.start("127.0.0.1")
        val token = connection.url.substringAfter('#')

        client.newCall(Request.Builder().url(connection.displayUrl).build()).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("no-store", response.header("Cache-Control"))
            assertTrue(response.body!!.string().contains("bambi-config"))
        }

        val jsonBody = """{"password":""}""".toRequestBody("application/json".toMediaType())
        client.newCall(
            Request.Builder().url("${connection.displayUrl}/api/export").post(jsonBody).build(),
        ).execute().use { response ->
            assertEquals(401, response.code)
        }

        val expectedPayload = """{"format":"bambi-config","version":1}"""
        every { backups.export(any()) } returns expectedPayload
        client.newCall(
            Request.Builder()
                .url("${connection.displayUrl}/api/export")
                .header("Authorization", "Bearer $token")
                .post("""{"password":"contraseña"}""".toRequestBody("application/json".toMediaType()))
                .build(),
        ).execute().use { response ->
            val body = response.body?.string().orEmpty()
            assertEquals("Expected 200 but got ${response.code} with body: $body", 200, response.code)
            assertTrue(body.contains("bambi-config"))
        }
        verify(exactly = 1) { backups.export("contraseña") }
    }

    @Test
    fun `import updates state on success and flags partial import if write fails mid-way`() {
        val connection = server.start("127.0.0.1")
        val token = connection.url.substringAfter('#')

        every { backups.import("raw-backup", "secret") } returns true
        client.newCall(
            Request.Builder()
                .url("${connection.displayUrl}/api/import")
                .header("Authorization", "Bearer $token")
                .post("""{"password":"secret","file":"raw-backup"}""".toRequestBody("application/json".toMediaType()))
                .build(),
        ).execute().use { response ->
            assertEquals(200, response.code)
            assertTrue(response.body!!.string().contains("\"hasKeys\":true"))
        }
        assertTrue(server.imported.value)
        assertFalse(server.partialImport.value)

        // Restart session and simulate validation error vs mid-write crash
        val second = server.start("127.0.0.1")
        val secondToken = second.url.substringAfter('#')
        every { backups.import("bad", "") } throws BackupException(BackupError.WRONG_PASSWORD)
        client.newCall(
            Request.Builder()
                .url("${second.displayUrl}/api/import")
                .header("Authorization", "Bearer $secondToken")
                .post("""{"password":"","file":"bad"}""".toRequestBody("application/json".toMediaType()))
                .build(),
        ).execute().use { response ->
            assertEquals(400, response.code)
            assertTrue(response.body!!.string().contains("wrong_password"))
        }
        assertFalse(server.imported.value)

        every { backups.import("crash", "") } throws RuntimeException("disk error")
        client.newCall(
            Request.Builder()
                .url("${second.displayUrl}/api/import")
                .header("Authorization", "Bearer $secondToken")
                .post("""{"password":"","file":"crash"}""".toRequestBody("application/json".toMediaType()))
                .build(),
        ).execute().use { response ->
            assertEquals(500, response.code)
            assertTrue(response.body!!.string().contains("partial_import"))
        }
        assertTrue(server.imported.value)
        assertTrue(server.partialImport.value)
    }
}