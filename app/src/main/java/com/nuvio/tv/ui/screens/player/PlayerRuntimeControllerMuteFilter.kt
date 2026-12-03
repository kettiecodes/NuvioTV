package com.nuvio.tv.ui.screens.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MUTE_FILTER_TICK_MS = 40L
/** Position jumps bigger than these mean a seek, so pending windows are dropped. */
private const val MUTE_FILTER_BACK_JUMP_MS = 1_500L
private const val MUTE_FILTER_FORWARD_JUMP_MS = 3_000L

/**
 * Watches the visible subtitle line and mutes the player around words from
 * assets/mute_words.txt. Works for both ExoPlayer and mpv, and for embedded and add-on
 * subtitles, as long as a subtitle track is turned on.
 */
internal fun PlayerRuntimeController.startMuteFilter() {
    muteFilterJob?.cancel()
    muteFilterJob = scope.launch {
        val matcher = withContext(Dispatchers.IO) { MuteWordList.load(context) }
        while (isActive) {
            runCatching { tickMuteFilter(matcher) }
            delay(MUTE_FILTER_TICK_MS)
        }
    }
}

private fun PlayerRuntimeController.tickMuteFilter(matcher: MuteWordMatcher) {
    val state = muteFilterState
    val style = currentPlayerSettingsForReport.subtitleStyle
    if (!style.muteFilterEnabled || matcher.isEmpty) {
        state.resetTiming()
        applyMuteFilterOutput(false)
        return
    }
    val position = currentPlaybackPositionMs()
    if (position == null || position < 0L) {
        applyMuteFilterOutput(false)
        return
    }

    val last = state.lastPositionMs
    if (last >= 0L && (position < last - MUTE_FILTER_BACK_JUMP_MS || position > last + MUTE_FILTER_FORWARD_JUMP_MS)) {
        state.resetTiming()
    }
    state.lastPositionMs = position

    val rawText = if (isUsingMpvEngine()) {
        mpvView?.currentSubtitleText()
    } else {
        subtitleCueTracker.state.value.takeIf { it.visible }?.text
    }
    val text = rawText?.let(MuteFilterTiming::cleanText)?.takeIf { it.isNotEmpty() }

    if (text != state.lastText) {
        if (state.lineFlagged && style.muteFilterWholeLine) {
            state.windows = state.windows + MuteWindow(position, position + MuteFilterTiming.LINE_TAIL_MS)
        }
        state.lastText = text
        state.lineFlagged = false
        if (text != null) {
            val matches = matcher.find(text)
            if (matches.isNotEmpty()) {
                state.lineFlagged = true
                state.windows = state.windows + MuteFilterTiming.wordWindows(text, matches, position)
            }
        }
    }

    state.windows = state.windows.filter { it.endMs >= position }
    val muted = (style.muteFilterWholeLine && state.lineFlagged) || state.windows.any { position in it }
    applyMuteFilterOutput(muted)
}

private fun PlayerRuntimeController.applyMuteFilterOutput(muted: Boolean) {
    val state = muteFilterState
    val target: Any? = if (isUsingMpvEngine()) mpvView else _exoPlayer
    if (target == null) {
        state.appliedTarget = null
        state.appliedMuted = false
        return
    }
    if (target === state.appliedTarget && muted == state.appliedMuted) return
    when (target) {
        is NuvioMpvSurfaceView -> target.setFilterMuted(muted)
        is androidx.media3.exoplayer.ExoPlayer -> target.volume = if (muted) 0f else 1f
    }
    // A previous engine may still be alive after a switch; make sure it is not left silent.
    val previous = state.appliedTarget
    if (previous != null && previous !== target && state.appliedMuted) {
        when (previous) {
            is NuvioMpvSurfaceView -> runCatching { previous.setFilterMuted(false) }
            is androidx.media3.exoplayer.ExoPlayer -> runCatching { previous.volume = 1f }
        }
    }
    state.appliedTarget = target
    state.appliedMuted = muted
}
