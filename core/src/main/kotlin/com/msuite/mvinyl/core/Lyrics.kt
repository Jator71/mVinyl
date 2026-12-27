package com.msuite.mvinyl.core

/** `startMs` is null when the lyrics don't say when a line is sung. */
data class LyricLine(val text: String, val startMs: Long?)

data class Lyrics(val lines: List<LyricLine>) {
    /** Whether they can follow the song. */
    val timed: Boolean = lines.any { it.startMs != null }

    /** The line being sung at a moment, or -1 before the first one. */
    fun lineAt(positionMs: Long): Int = lines.indexOfLast { it.startMs != null && it.startMs <= positionMs }
}
