package com.shieldstream.tv.domain

/** Deduce si el enlace de un addon de Stremio está listo para verse ya: cada addon lo marca a su manera. */
object AddonStreamStatus {
    private val READY = Regex("⚡|\\+]|(?<![a-z])(instant|cached)(?![a-z])", RegexOption.IGNORE_CASE)
    private val NOT_READY = Regex("⏳|⬇|(?<![a-z])(uncached|not cached|download)(?![a-z])", RegexOption.IGNORE_CASE)

    /**
     * [name] y [text] son los del resultado. Sin ninguna marca, un enlace directo que no viene de un torrent
     * ([isTorrent] = false) está listo; de un torrent no se sabe y se deja como no listo.
     */
    fun isReady(name: String, text: String, isTorrent: Boolean): Boolean = when {
        NOT_READY.containsMatchIn(name) -> false
        READY.containsMatchIn(name) -> true
        "⏳" in text || text.contains("uncached", ignoreCase = true) -> false
        "⚡" in text -> true
        else -> !isTorrent
    }
}
