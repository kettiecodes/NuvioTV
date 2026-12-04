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
        val presetWords = withContext(Dispatchers.IO) { MuteWordPresets.load(context) }
        while (isActive) {
            runCatching { tickMuteFilter(currentMuteMatcher(presetWords)) }
            delay(MUTE_FILTER_TICK_MS)
        }
    }
}

/** Rebuilds the matcher only when the word choices change. */
private fun PlayerRuntimeController.currentMuteMatcher(presetWords: Map<String, List<String>>): MuteWordMatcher {
    val style = currentPlayerSettingsForReport.subtitleStyle
    val selection = MuteWordSelection(
        presets = style.muteFilterPresets,
        allowedWords = style.muteFilterAllowedWords,
        customWords = style.muteFilterCustomWords
    )
    val state = muteFilterState
    if (selection != state.selection) {
        state.selection = selection
        state.matcher = MuteWordMatcher(selection.phrases(presetWords))
    }
    return state.matcher
}

private fun PlayerRuntimeController.tickMuteFilter(matcher: MuteWordMatcher) {
    val state = muteFilterState
    val style = currentPlayerSettingsForReport.subtitleStyle
    applyMuteFilterSubtitleHiding(style.muteFilterEnabled && style.muteFilterHideSubtitles)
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

/**
 * Hides the on-screen subtitles while leaving the track selected, so cues keep arriving for
 * the filter. Re-applied every tick because the player views can be recreated mid-session.
 */
private fun PlayerRuntimeController.applyMuteFilterSubtitleHiding(hidden: Boolean) {
    val state = muteFilterState
    mpvView?.setFilterHidesSubtitles(hidden)
    val playerView = exoPlayerView
    if (hidden) {
        playerView?.subtitleView?.let { if (it.visibility != android.view.View.INVISIBLE) it.visibility = android.view.View.INVISIBLE }
        playerView?.findViewById<android.view.View>(com.nuvio.tv.R.id.libass_overlay_container_gl)?.let {
            if (it.visibility != android.view.View.INVISIBLE) it.visibility = android.view.View.INVISIBLE
        }
        state.hidingSubtitles = true
    } else if (state.hidingSubtitles) {
        playerView?.subtitleView?.visibility = android.view.View.VISIBLE
        playerView?.findViewById<android.view.View>(com.nuvio.tv.R.id.libass_overlay_container_gl)?.visibility =
            android.view.View.VISIBLE
        state.hidingSubtitles = false
    }
}
