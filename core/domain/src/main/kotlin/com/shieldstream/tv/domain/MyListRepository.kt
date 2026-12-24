package com.shieldstream.tv.domain

import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class MyListEntry(val type: MediaType, val id: String, val addedAt: Long) {
    val key: String get() = keyOf(type, id)

    companion object {
        fun keyOf(type: MediaType, id: String) = "${type.name}_$id"
    }
}

data class MyListChange(val profileId: String, val type: MediaType, val id: String, val added: Boolean)

/** Cambios de «Mi lista» que Trakt aún no ha confirmado, como `+TV_1` (añadida) o `-TV_1` (quitada). */
data class PendingListChanges(val raw: Set<String> = emptySet()) {
    val added: Set<String> get() = keys('+')
    val removed: Set<String> get() = keys('-')

    /** Apunta un cambio; si había otro del mismo título, manda el último. */
    fun record(key: String, added: Boolean) =
        PendingListChanges(raw - setOf("+$key", "-$key") + (if (added) "+$key" else "-$key"))

    /** Quita los ya enviados. Si mientras tanto el título cambió en sentido contrario, ese cambio sigue pendiente. */
    fun confirm(keys: Set<String>, added: Boolean) =
        PendingListChanges(raw - keys.mapTo(HashSet()) { if (added) "+$it" else "-$it" })

    private fun keys(sign: Char) = raw.filter { it.startsWith(sign) }.mapTo(LinkedHashSet()) { it.drop(1) }
}

object MyListSync {
    /**
     * Lo que hay que quitar de «Mi lista» porque ya no está en la watchlist de Trakt. Trakt saca él solo una serie en
     * cuanto se ve un capítulo; eso no es que el usuario la haya quitado, así que las series empezadas se quedan.
     */
    fun removedRemotely(
        localKeys: Set<String>,
        previousRemoteKeys: Set<String>,
        remoteKeys: Set<String>,
        startedProgressKeys: Set<String>,
    ): List<String> {
        val started = startedProgressKeys.mapNotNullTo(HashSet()) { key ->
            key.split(':').takeIf { it.size == 4 && it[0] == "tv" }?.let { MyListEntry.keyOf(MediaType.TV, it[1]) }
        }
        return localKeys.filter { it in previousRemoteKeys && it !in remoteKeys && it !in started }
    }
}

interface MyListRepository {
    val entries: StateFlow<List<MyListEntry>>

    fun contains(type: MediaType, id: String): Boolean

    fun add(type: MediaType, id: String)

    /** Añade a la lista de otro perfil (p. ej. al aprobar una petición familiar). */
    fun addFor(profileId: String, type: MediaType, id: String)

    fun remove(type: MediaType, id: String)

    val changes: SharedFlow<MyListChange>

    fun importRemote(added: List<MyListEntry>, removedKeys: Collection<String>)
}
