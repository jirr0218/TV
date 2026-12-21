package com.shieldstream.tv.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cambio dólar → euro del día, sin clave de API (Frankfurter, con datos del Banco Central Europeo). TMDB da el
 * presupuesto y la recaudación en dólares; con este cambio la ficha los enseña en euros.
 */
@Singleton
class ExchangeRateClient @Inject constructor(base: OkHttpClient) {
    private val client = base.newBuilder()
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    @Volatile private var cached: Double? = null
    @Volatile private var cachedAt = 0L

    /** Euros por dólar, o `null` si no se pudo pedir (entonces la ficha deja los dólares). */
    suspend fun usdToEur(): Double? {
        val now = System.currentTimeMillis()
        cached?.let { if (now - cachedAt < TTL_MS) return it }
        val request = Request.Builder().url("$BASE/v1/latest?base=USD&symbols=EUR").build()
        val rate = runCatching {
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) parseRate(response.body?.string().orEmpty()) else null
                }
            }
        }.getOrNull()
        if (rate != null) {
            cached = rate
            cachedAt = now
        }
        return rate ?: cached
    }

    companion object {
        private const val BASE = "https://api.frankfurter.dev"
        private const val TTL_MS = 12 * 60 * 60 * 1000L
        private val EUR = Regex("\"EUR\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)")

        /** Saca el cambio a EUR del JSON de Frankfurter. */
        internal fun parseRate(json: String): Double? =
            EUR.find(json)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it in 0.1..10.0 }
    }
}
