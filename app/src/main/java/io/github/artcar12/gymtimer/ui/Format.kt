package io.github.artcar12.gymtimer.ui

import java.util.Locale

/** Ported from the gym-timer PWA's `src/ui/format.ts` and `parseCustom`. */
object Format {
    /** Shortest and longest custom duration (doc-1: 5 s to 99:59). */
    const val CUSTOM_MIN_MS = 5_000L
    const val CUSTOM_MAX_MS = (99 * 60 + 59) * 1_000L

    /** Whole seconds shown for [ms]: rounded up, so 9.001 s shows as 10. */
    fun displaySeconds(ms: Long): Long = if (ms <= 0) 0 else (ms + 999) / 1_000

    /** `mm:ss` for [ms], ceiling to whole seconds. Minutes are not capped at 59. */
    fun mmss(ms: Long): String {
        val s = displaySeconds(ms)
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    }

    /** Short chip label: `30s`, `90s`, `2m`, `1:45`. */
    fun presetLabel(ms: Long): String {
        val s = displaySeconds(ms)
        return when {
            s <= 90 -> "${s}s"
            s % 60 == 0L -> "${s / 60}m"
            else -> String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
        }
    }

    private val CUSTOM = Regex("""^\s*(?:(\d{1,3})[:.,])?(\d{1,4})\s*$""")

    /**
     * Parse `m:ss` (or `m.ss` / `m,ss`, since numeric keypads may lack a colon) or plain seconds into ms; null if it
     * isn't a time within [CUSTOM_MIN_MS]..[CUSTOM_MAX_MS].
     */
    fun parseCustom(text: String): Long? {
        val m = CUSTOM.matchEntire(text) ?: return null
        val minText = m.groupValues[1]
        val min = if (minText.isEmpty()) 0L else minText.toLong()
        val sec = m.groupValues[2].toLong()
        if (minText.isNotEmpty() && sec > 59) return null
        val ms = (min * 60 + sec) * 1_000
        return ms.takeIf { it in CUSTOM_MIN_MS..CUSTOM_MAX_MS }
    }
}
