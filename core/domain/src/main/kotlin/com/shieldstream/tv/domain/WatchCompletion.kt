package com.shieldstream.tv.domain

/** Decide si salir del reproductor en este punto cuenta como haber terminado (ya solo quedaban los créditos). */
object WatchCompletion {
    /** Créditos marcados antes de este punto son datos dudosos: no bastan para dar algo por visto. */
    private const val MIN_CREDITS_FRACTION = 0.80
    private const val UNMARKED_CREDITS_MS = 2 * 60_000L
    private const val MIN_DURATION_FOR_UNMARKED_MS = 15 * 60_000L

    fun isFinished(positionMs: Long, durationMs: Long, segments: SkipSegments): Boolean {
        if (durationMs <= 0 || positionMs <= 0) return false
        val creditsStart = segments.outro?.startMs
            ?.takeIf { it < durationMs && it >= durationMs * MIN_CREDITS_FRACTION }
        if (creditsStart != null) return positionMs >= creditsStart
        return durationMs >= MIN_DURATION_FOR_UNMARKED_MS && durationMs - positionMs <= UNMARKED_CREDITS_MS
    }
}
