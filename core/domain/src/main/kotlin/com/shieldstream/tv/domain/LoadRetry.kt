package com.shieldstream.tv.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest

/** Resultado de una carga; [incomplete] si a algún título le falló la red y merece la pena volver a pedirlo. */
data class LoadAttempt<T>(val value: T, val incomplete: Boolean)

val LOAD_RETRY_DELAYS_MS = listOf(5_000L, 20_000L, 60_000L)

/**
 * Como `mapLatest`, pero si la carga queda incompleta enseña lo que hay y lo reintenta unas pocas veces. Sin esto, un
 * título que fallaba al abrir la app no volvía a salir hasta que cambiaba la lista, como si se hubiera borrado.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <Q, T> Flow<Q>.mapLatestRetrying(
    delaysMs: List<Long> = LOAD_RETRY_DELAYS_MS,
    load: suspend (Q) -> LoadAttempt<T>,
): Flow<T> = transformLatest { query ->
    var attempt = load(query)
    emit(attempt.value)
    for (wait in delaysMs) {
        if (!attempt.incomplete) break
        delay(wait)
        attempt = load(query)
        emit(attempt.value)
    }
}
