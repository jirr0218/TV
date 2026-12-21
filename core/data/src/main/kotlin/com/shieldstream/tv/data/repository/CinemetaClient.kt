package com.shieldstream.tv.data.repository

import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Nota de IMDb de un título, sin clave de API: el catálogo público de Cinemeta (el de Stremio) la trae como
 * `imdbRating`. TMDB no da la nota de IMDb, solo la suya.
 */
@Singleton
class CinemetaClient @Inject constructor(base: OkHttpClient) {
    private val client = base.newBuilder()
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    /** Lo ya pedido en esta sesión (también las notas que no existen, como `null`). */
    private val cache = ConcurrentHashMap<String, Optional>()

    private class Optional(val value: Float?)

    /** Nota de IMDb (0–10) de [imdbId], o `null` si no hay o no se pudo pedir. */
    suspend fun imdbRating(type: MediaType, imdbId: String): Float? {
        if (!ID.matches(imdbId)) return null
        cache[imdbId]?.let { return it.value }
        val kind = if (type == MediaType.TV) "series" else "movie"
        val request = Request.Builder().url("$BASE/meta/$kind/$imdbId.json").build()
        val answered = runCatching {
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) Optional(parseRating(response.body?.string().orEmpty())) else null
                }
            }
        }.getOrNull() ?: return null // un fallo de red no se guarda: la próxima vez se vuelve a intentar
        cache[imdbId] = answered
        return answered.value
    }

    companion object {
        private const val BASE = "https://v3-cinemeta.strem.io"
        private val ID = Regex("tt\\d{5,10}")
        private val RATING = Regex("\"imdbRating\"\\s*:\\s*\"([0-9]+(?:\\.[0-9]+)?)\"")

        /** Saca `imdbRating` del JSON de Cinemeta. */
        internal fun parseRating(json: String): Float? =
            RATING.find(json)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f && it <= 10f }
    }
}
