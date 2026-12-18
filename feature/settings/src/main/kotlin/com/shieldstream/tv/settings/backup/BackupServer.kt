package com.shieldstream.tv.settings.backup

import android.content.Context
import android.util.Base64
import com.shieldstream.tv.domain.BackupException
import com.shieldstream.tv.domain.ConfigFileRepository
import com.shieldstream.tv.model.Lang
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response
import java.io.DataInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val SESSION_DURATION_MS = 10 * 60 * 1000L
private const val MAX_BODY_BYTES = 5 * 1024 * 1024L

data class BackupConnection(val url: String, val displayUrl: String, val expiresAt: Long)

/**
 * Página temporal en la red local para descargar la copia de esta tele o subir una, desde el móvil o el PC. Solo entra
 * quien tenga el código del QR.
 */
class BackupServer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backups: ConfigFileRepository,
) {
    private var server: LocalServer? = null
    private val _imported = MutableStateFlow(false)
    val imported: StateFlow<Boolean> = _imported.asStateFlow()
    private val _partialImport = MutableStateFlow(false)
    val partialImport: StateFlow<Boolean> = _partialImport.asStateFlow()

    @Synchronized
    fun start(): BackupConnection = start(advertisedAddress = null)

    @Synchronized
    internal fun start(advertisedAddress: String?): BackupConnection {
        stop()
        _imported.value = false
        _partialImport.value = false
        val token = Base64.encodeToString(
            ByteArray(32).also(SecureRandom()::nextBytes),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val expiresAt = System.currentTimeMillis() + SESSION_DURATION_MS
        val html = context.assets.open("backup.html").bufferedReader().use { it.readText() }
            .replace("{{lang}}", if (Lang.isEnglish) "en" else "es")
        val address = advertisedAddress ?: localIpv4Address() ?: throw IOException("no network")
        val local = LocalServer(address, html, token, expiresAt)
        try {
            local.start(5_000)
        } catch (e: Exception) {
            local.stop()
            throw e
        }
        server = local
        val displayUrl = "http://$address:${local.listeningPort}"
        return BackupConnection("$displayUrl/#$token", displayUrl, expiresAt)
    }

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
    }

    private inner class LocalServer(
        address: String,
        private val html: String,
        private val token: String,
        private val expiresAt: Long,
    ) : NanoHTTPD(address, 0) {
        override fun serve(session: IHTTPSession): Response {
            if (System.currentTimeMillis() >= expiresAt) return error(Response.Status.GONE, "expired")
            if (session.method == Method.GET && session.uri == "/") return response(Response.Status.OK, "text/html; charset=utf-8", html)
            if (session.method != Method.POST) return error(Response.Status.NOT_FOUND, "not_found")
            val supplied = session.headers["authorization"]?.removePrefix("Bearer ").orEmpty().toByteArray()
            if (!MessageDigest.isEqual(supplied, token.toByteArray())) {
                // Consumir el cuerpo: si no, se queda en la conexión reutilizada y estropea la petición siguiente.
                val pending = session.headers["content-length"]?.toLongOrNull() ?: 0L
                if (pending in 1..MAX_BODY_BYTES) DataInputStream(session.inputStream).readFully(ByteArray(pending.toInt()))
                return error(Response.Status.UNAUTHORIZED, "unauthorized")
            }
            var writingImport = false
            return try {
                val length = session.headers["content-length"]?.toLongOrNull()
                if (length == null || length !in 1..MAX_BODY_BYTES) return error(Response.Status.BAD_REQUEST, "damaged")
                // A mano y en UTF-8: parseBody leería las contraseñas y los nombres con tildes como ASCII.
                val bytes = ByteArray(length.toInt())
                DataInputStream(session.inputStream).readFully(bytes)
                val body = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
                val password = body["password"]?.jsonPrimitive?.content.orEmpty()
                when (session.uri) {
                    "/api/export" -> response(Response.Status.OK, "application/octet-stream", backups.export(password))
                    "/api/import" -> {
                        writingImport = true
                        val hasKeys = backups.import(body["file"]?.jsonPrimitive?.content.orEmpty(), password)
                        _imported.value = true
                        response(Response.Status.OK, "application/json", buildJsonObject { put("hasKeys", hasKeys) }.toString())
                    }
                    else -> error(Response.Status.NOT_FOUND, "not_found")
                }
            } catch (e: BackupException) {
                error(Response.Status.BAD_REQUEST, e.error.code)
            } catch (_: Throwable) {
                // Si el fallo ocurre a mitad de aplicar la copia (o por falta de memoria), reiniciar igualmente para no dejar estado inconsistente en RAM.
                if (writingImport) {
                    _partialImport.value = true
                    _imported.value = true
                    error(Response.Status.INTERNAL_ERROR, "partial_import")
                } else {
                    error(Response.Status.INTERNAL_ERROR, "failed")
                }
            }
        }
    }

    private fun error(status: Response.Status, code: String) =
        response(status, "application/json", buildJsonObject { put("error", code) }.toString())

    private fun response(status: Response.Status, mimeType: String, body: String): Response {
        val bytes = body.toByteArray(Charsets.UTF_8)
        return NanoHTTPD.newFixedLengthResponse(status, mimeType, bytes.inputStream(), bytes.size.toLong()).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'")
        }
    }

    private fun localIpv4Address(): String? = NetworkInterface.getNetworkInterfaces().toList()
        .sortedBy { if (it.name == "wlan0") 0 else if (it.name == "eth0") 1 else 2 }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
        ?.hostAddress
        ?.substringBefore('%')
}
