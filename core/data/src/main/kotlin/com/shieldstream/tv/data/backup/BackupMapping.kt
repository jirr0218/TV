package com.shieldstream.tv.data.backup

import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitleColor
import com.shieldstream.tv.model.SubtitleEdge
import com.shieldstream.tv.model.SubtitleFont
import com.shieldstream.tv.model.WatchProgress

/** Progreso de la tele («movie:id», «tv:id:t:e», en ms) al del archivo (en segundos) y al revés. */
object ProgressMapping {
    fun toBackup(key: String, p: WatchProgress): BackupProgress? {
        val parts = key.split(':')
        val item: BackupItem
        var season: Int? = null
        var episode: Int? = null
        when {
            parts.size == 2 && parts[0] == "movie" -> item = BackupItem(parts[1], "MOVIE")
            parts.size == 4 && parts[0] == "tv" -> {
                item = BackupItem(parts[1], "TV")
                season = parts[2].toIntOrNull() ?: return null
                episode = parts[3].toIntOrNull() ?: return null
            }
            else -> return null
        }
        return BackupProgress(item, season, episode, p.positionMs / 1000.0, p.durationMs / 1000.0, p.updatedAt, p.isWatched)
    }

    fun fromBackup(saved: BackupProgress): Pair<String, WatchProgress>? {
        val id = saved.item.id.takeIf { it.isNotBlank() && ':' !in it } ?: return null
        val season = saved.season
        val episode = saved.episode
        val key = when {
            saved.item.type == "MOVIE" -> WatchProgress.movieKey(id)
            saved.item.type == "TV" && season != null && episode != null -> WatchProgress.episodeKey(id, season, episode)
            else -> return null
        }
        var duration = (saved.durationSec * 1000).toLong().coerceAtLeast(0)
        var position = (saved.positionSec * 1000).toLong().coerceAtLeast(0)
        // «Visto» sin duración (marcado a mano): la tele lo entiende como posición = duración.
        if (saved.finished) {
            duration = duration.coerceAtLeast(1)
            position = duration
        }
        if (duration <= 0) return null
        return key to WatchProgress(position.coerceAtMost(duration), duration, saved.updatedAt)
    }
}

private val windowsColors = listOf(SubtitleColor.WHITE, SubtitleColor.YELLOW, SubtitleColor.GREEN, SubtitleColor.CYAN, SubtitleColor.RED)
private val windowsBackgrounds = listOf(SubtitleColor.TRANSPARENT, SubtitleColor.SHADE, SubtitleColor.BLACK)
private const val NO_EDGE = 2

fun SubtitleAppearance.toBackup() = BackupSubtitleStyle(
    size = sizePercent,
    position = verticalPositionPercent,
    font = font.ordinal,
    color = windowsColors.indexOf(textColor).coerceAtLeast(0),
    background = windowsBackgrounds.indexOf(backgroundColor).coerceAtLeast(0),
    edge = if (outlineColor == SubtitleColor.TRANSPARENT) NO_EDGE else edge.ordinal,
    original = applyEmbeddedStyles,
)

fun BackupSubtitleStyle.toAppearance() = SubtitleAppearance(
    sizePercent = size,
    verticalPositionPercent = position,
    textColor = windowsColors.getOrElse(color) { SubtitleColor.WHITE },
    backgroundColor = windowsBackgrounds.getOrElse(background) { SubtitleColor.TRANSPARENT },
    outlineColor = if (edge == NO_EDGE) SubtitleColor.TRANSPARENT else SubtitleColor.BLACK,
    applyEmbeddedStyles = original,
    font = SubtitleFont.entries.getOrElse(font) { SubtitleFont.DEFAULT },
    edge = SubtitleEdge.entries.getOrElse(edge) { SubtitleEdge.OUTLINE },
)
