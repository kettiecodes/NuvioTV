package com.nuvio.tv.ui.screens.player

import android.content.Context

/**
 * Word-list mute filter ("CleanMute").
 *
 * The player only knows *what* was said from the subtitles, and a subtitle line usually
 * covers a whole sentence. To mute just the offending word, its spoken time is estimated
 * from where it sits in the line: people speak at a fairly steady rate, so a word halfway
 * through the text was said roughly halfway through the line. Padding around each estimate
 * grows the further into the line the word is, because the estimate drifts with distance.
 */
internal class MuteWordMatcher(phrases: List<String>) {

    private val pattern: Regex? = phrases
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()
        // Longer phrases first so "oh my god" wins over "god" at the same position.
        .sortedByDescending { it.length }
        .map { phrase ->
            phrase.split(WHITESPACE).joinToString("""[\s\-,.!?]+""") { token ->
                // A trailing * also matches longer forms of the word: "fuck*" -> fucking.
                if (token.length > 1 && token.endsWith("*")) {
                    Regex.escape(token.dropLast(1)) + """[\p{L}\p{N}']*"""
                } else {
                    Regex.escape(token.trimEnd('*'))
                }
            }
        }
        .takeIf { it.isNotEmpty() }
        ?.let { alternatives ->
            Regex(
                """(?<![\p{L}\p{N}])(?:${alternatives.joinToString("|")})(?![\p{L}\p{N}])""",
                RegexOption.IGNORE_CASE
            )
        }

    val isEmpty: Boolean get() = pattern == null

    /** Ranges of flagged words or phrases within [text]. */
    fun find(text: String): List<IntRange> =
        pattern?.findAll(text)?.map { it.range }?.toList().orEmpty()

    companion object {
        private val WHITESPACE = Regex("""\s+""")
    }
}

internal data class MuteWindow(val startMs: Long, val endMs: Long) {
    operator fun contains(positionMs: Long): Boolean = positionMs in startMs..endMs
}

internal object MuteFilterTiming {
    /** About 15 characters a second, a typical speaking rate measured against subtitle text. */
    const val MS_PER_CHAR = 65L
    const val MIN_WORD_MS = 350L
    const val BASE_PAD_BEFORE_MS = 250L
    const val BASE_PAD_AFTER_MS = 300L
    /** Extra padding, as a fraction of how far into the line the word is. */
    const val DRIFT_FRACTION = 0.15
    /** Tail kept muted after a flagged line disappears in whole-line mode. */
    const val LINE_TAIL_MS = 300L

    private val TAGS = Regex("""<[^>]*>|\{[^}]*\}""")
    private val SPACES = Regex("""\s+""")

    /** Strips formatting tags and folds line breaks, so character positions track speech. */
    fun cleanText(raw: String): String =
        TAGS.replace(raw, "").replace('\u2019', '\'').replace('\u2018', '\'').replace("\\N", " ").replace("\\n", " ").let { SPACES.replace(it, " ") }.trim()

    /**
     * Mute windows, in playback milliseconds, for the flagged words in a line that appeared
     * on screen at [onsetMs].
     */
    fun wordWindows(cleanText: String, matches: List<IntRange>, onsetMs: Long): List<MuteWindow> =
        matches.map { range ->
            val offset = range.first * MS_PER_CHAR
            val duration = maxOf(MIN_WORD_MS, (range.last - range.first + 1) * MS_PER_CHAR)
            val drift = (offset * DRIFT_FRACTION).toLong()
            MuteWindow(
                startMs = onsetMs + offset - BASE_PAD_BEFORE_MS - drift,
                endMs = onsetMs + offset + duration + BASE_PAD_AFTER_MS + drift
            )
        }
}

/** The built-in word lists shipped in assets/mute_words_<id>.txt. */
internal object MuteWordPresets {
    const val BLASPHEMY = "blasphemy"
    const val SWEARING = "swearing"
    const val SLURS = "slurs"
    val ids: List<String> = listOf(BLASPHEMY, SWEARING, SLURS)

    @Volatile
    private var cache: Map<String, List<String>>? = null

    /** Words of every preset, in file order. Reads the assets once. */
    fun load(context: Context): Map<String, List<String>> {
        cache?.let { return it }
        val loaded = ids.associateWith { id ->
            runCatching {
                context.assets.open("mute_words_$id.txt").bufferedReader().useLines { lines ->
                    lines.map { it.substringBefore('#').trim() }
                        .filter { it.isNotEmpty() }
                        .distinctBy { it.lowercase() }
                        .toList()
                }
            }.getOrDefault(emptyList())
        }
        cache = loaded
        return loaded
    }
}

/** What the user picked: which lists are on, which of their words are off, and their own words. */
internal data class MuteWordSelection(
    val presets: Set<String>,
    val allowedWords: Set<String>,
    val customWords: List<String>
) {
    fun phrases(presetWords: Map<String, List<String>>): List<String> {
        val fromPresets = MuteWordPresets.ids
            .filter { it in presets }
            .flatMap { presetWords[it].orEmpty() }
            .filter { it.lowercase() !in allowedWords }
        return fromPresets + customWords
    }
}

/** Per-session state of the mute filter loop. */
internal class MuteFilterState {
    var lastText: String? = null
    var lineFlagged: Boolean = false
    var windows: List<MuteWindow> = emptyList()
    var lastPositionMs: Long = -1L
    var appliedMuted: Boolean = false
    var appliedTarget: Any? = null
    var selection: MuteWordSelection? = null
    var matcher: MuteWordMatcher = MuteWordMatcher(emptyList())
    var hidingSubtitles: Boolean = false

    fun resetTiming() {
        lastText = null
        lineFlagged = false
        windows = emptyList()
    }
}
