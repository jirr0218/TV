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
