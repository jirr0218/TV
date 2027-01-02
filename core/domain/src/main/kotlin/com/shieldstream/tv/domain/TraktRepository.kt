package com.shieldstream.tv.domain

import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Aplicación de Trakt con la que se inicia sesión: la que trae Bambi o la propia de cada uno ([ownClientId], en Ajustes).
 * Trakt solo deja entrar en una aplicación gratuita a su dueño y a unos pocos invitados; con la suya, cada cual entra
 * sin depender de nadie.
 */
class TraktCredentials(
    clientId: String,
    clientSecret: String = "",
    redirectUri: String = OUT_OF_BAND,
    private val ownClientId: () -> String? = { null },
    /** Avisa al empezar y cada vez que cambia [ownClientId]. */
    val changes: Flow<Unit> = emptyFlow(),
) {
    val builtInClientId: String = clientId
    private val builtInSecret = clientSecret
    private val builtInRedirect = redirectUri

    private val own: String? get() = ownClientId()?.trim()?.takeIf { it.isNotEmpty() && it != builtInClientId }

    val clientId: String get() = own ?: builtInClientId

    /** Las aplicaciones nuevas de Trakt no tienen clave secreta. */
    val clientSecret: String get() = if (own == null) builtInSecret else ""
    val redirectUri: String get() = if (own == null) builtInRedirect else OUT_OF_BAND
    val isConfigured: Boolean get() = clientId.isNotBlank()

    /** Una sesión solo vale con la aplicación con la que se abrió; las de antes de guardarlo son de la de Bambi. */
    fun owns(sessionClientId: String): Boolean = sessionClientId.ifBlank { builtInClientId } == clientId

    companion object {
        const val OUT_OF_BAND = "urn:ietf:wg:oauth:2.0:oob"
    }
}

data class TraktDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

sealed interface TraktAuthPoll {
    data object Pending : TraktAuthPoll
    data object SlowDown : TraktAuthPoll
    data class Connected(val username: String) : TraktAuthPoll
    data object Expired : TraktAuthPoll
    data object Denied : TraktAuthPoll
    data class Failed(val message: String) : TraktAuthPoll
}

enum class ScrobbleAction { START, PAUSE, STOP }

sealed interface TraktRatingTarget {
    data class Movie(val tmdbId: String) : TraktRatingTarget
    data class Show(val tmdbId: String) : TraktRatingTarget
    data class Episode(val showTmdbId: String, val season: Int, val episode: Int) : TraktRatingTarget
}

interface TraktRepository {
    val isConfigured: Boolean
    val isConnected: Boolean

    suspend fun requestDeviceCode(): Result<TraktDeviceCode>

    suspend fun pollDeviceToken(profileId: String, code: TraktDeviceCode): TraktAuthPoll

    suspend fun disconnect(profileId: String)

    /** Hasta [limit] recomendaciones (Trakt admite como máximo 100 por petición). */
    suspend fun recommendations(profileId: String, type: MediaType, limit: Int = 40): List<String>

    suspend fun getRating(target: TraktRatingTarget): Int?

    suspend fun setRating(target: TraktRatingTarget, rating: Int?)

    /** Todo lo visto entre [from] y [to]; null si no hay cuenta enlazada. */
    suspend fun history(from: Long, to: Long): List<com.shieldstream.tv.model.YearPlay>? = null

    fun syncActive(force: Boolean = false)

    fun scrobble(progressKey: String, fraction: Float, action: ScrobbleAction)

    fun setWatched(progressKeys: Collection<String>, watched: Boolean)
}
