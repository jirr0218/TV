package com.shieldstream.tv.domain

import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.WatchProgress

data class ContinueEntry(
    val type: MediaType,
    val id: String,
    val season: Int?,
    val episode: Int?,
    val progress: WatchProgress,
)

object ContinueWatching {
    fun entries(all: Map<String, WatchProgress>, filter: HomeFilter): List<ContinueEntry> {
        // Lo abierto solo unos segundos no cuenta: no debe tapar el capítulo que sí está a medias.
        val parsed = all.filterValues { it.isWatched || it.isResumable }
            .mapNotNull { (key, progress) -> parse(key, progress) }
        val movies = parsed.filter { it.type == MediaType.MOVIE }
        val shows = parsed
            .filter { it.type == MediaType.TV }
            .groupBy { it.id }
            .values
            .map { episodes -> 
                // Marcar una temporada entera pone la misma hora a todos: entonces cuenta el último capítulo.
                episodes.maxWith(compareBy({ it.progress.updatedAt }, { it.season }, { it.episode }))
            }
        return (movies + shows)
            .filter { it.progress.isResumable }
            .filter {
                when (filter) {
                    HomeFilter.ALL -> true
                    HomeFilter.MOVIES -> it.type == MediaType.MOVIE
                    HomeFilter.TV -> it.type == MediaType.TV
                }
            }
            .sortedByDescending { it.progress.updatedAt }
    }

    fun keysToRemove(all: Map<String, WatchProgress>, type: MediaType, id: String): List<String> =
        if (type == MediaType.MOVIE) {
            listOf(WatchProgress.movieKey(id))
        } else {
            all.filter { (key, progress) -> key.startsWith(WatchProgress.showPrefix(id)) && progress.isResumable }
                .keys.toList()
        }

    /**
     * Al quitar una serie cuyo último capítulo estaba casi acabado, la clave de ese capítulo: se da por visto en vez
     * de borrarlo, para que salga el siguiente. `null` si se quita algo que estaba de verdad a medias.
     */
    fun finishedKeyOnRemoval(all: Map<String, WatchProgress>, type: MediaType, id: String): String? {
        if (type != MediaType.TV) return null
        val latest = all
            .filter { (key, p) -> key.startsWith(WatchProgress.showPrefix(id)) && (p.isWatched || p.isResumable) }
            .maxByOrNull { it.value.updatedAt } ?: return null
        return latest.key.takeIf { latest.value.isResumable && latest.value.fraction >= NEARLY_FINISHED }
    }

    private const val NEARLY_FINISHED = 0.80f

    private fun parse(key: String, progress: WatchProgress): ContinueEntry? {
        val parts = key.split(':')
        return when {
            parts.size == 2 && parts[0] == "movie" ->
                ContinueEntry(MediaType.MOVIE, parts[1], null, null, progress)
            parts.size == 4 && parts[0] == "tv" ->
                ContinueEntry(
                    type = MediaType.TV,
                    id = parts[1],
                    season = parts[2].toIntOrNull() ?: return null,
                    episode = parts[3].toIntOrNull() ?: return null,
                    progress = progress,
                )
            else -> null
        }
    }
}
