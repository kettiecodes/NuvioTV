@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.addon.QrCodeOverlay
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.player.MuteWordPresets
import com.nuvio.tv.ui.theme.NuvioTheme

internal fun muteWordPresetLabel(presetId: String): String = when (presetId) {
    MuteWordPresets.BLASPHEMY -> "Blasphemy"
    MuteWordPresets.SWEARING -> "Swearing"
    MuteWordPresets.SLURS -> "Slurs"
    else -> presetId
}

/** Short summary for the settings row, e.g. "Blasphemy, Swearing + 3 own words". */
internal fun muteWordsSummary(style: SubtitleStyleSettings): String {
    val lists = MuteWordPresets.ids.filter { it in style.muteFilterPresets }.map(::muteWordPresetLabel)
    val own = style.muteFilterCustomWords.size
    val ownText = when (own) {
        0 -> null
        1 -> "1 own word"
        else -> "$own own words"
    }
    return when {
        lists.isEmpty() && ownText == null -> "Nothing selected"
        lists.isEmpty() -> ownText!!
        ownText == null -> lists.joinToString(", ")
        else -> lists.joinToString(", ") + " + " + ownText
    }
}

@Composable
internal fun MuteWordsDialog(
    style: SubtitleStyleSettings,
    onDismiss: () -> Unit,
    viewModel: MuteWordsViewModel = hiltViewModel()
) {
    val presetWords by viewModel.presetWords.collectAsStateWithLifecycle()
    val phoneState by viewModel.phoneState.collectAsStateWithLifecycle()
    var openPreset by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        firstFocus.requestFocusAfterFrames()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "Words to mute",
        subtitle = "Switch the built-in lists on or off, pick single words in each list, and add your own words from your phone.",
        width = 600.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
        ) {
            items(MuteWordPresets.ids, key = { "preset_$it" }) { presetId ->
                val words = presetWords[presetId].orEmpty()
                val enabled = presetId in style.muteFilterPresets
                val mutedCount = words.count { it.lowercase() !in style.muteFilterAllowedWords }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    MuteWordCard(
                        label = muteWordPresetLabel(presetId),
                        detail = if (enabled) "On · $mutedCount of ${words.size} words" else "Off",
                        checked = enabled,
                        onClick = { viewModel.setPresetEnabled(presetId, !enabled) },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (presetId == MuteWordPresets.ids.first()) Modifier.focusRequester(firstFocus) else Modifier)
                    )
                    MuteWordIconCard(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        label = "Choose ${muteWordPresetLabel(presetId)} words",
                        onClick = { openPreset = presetId }
                    )
                }
            }
            item(key = "own_header") {
                Text(
                    text = "Your own words",
                    style = MaterialTheme.typography.titleSmall,
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.padding(top = NuvioTheme.spacing.md)
                )
            }
            items(style.muteFilterCustomWords, key = { "own_$it" }) { word ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    MuteWordCard(
                        label = word,
                        detail = null,
                        checked = null,
                        onClick = {},
                        modifier = Modifier.weight(1f)
                    )
                    MuteWordIconCard(
                        icon = Icons.Outlined.Delete,
                        label = "Remove $word",
                        onClick = { viewModel.removeCustomWord(word) }
                    )
                }
            }
            item(key = "phone") {
                MuteWordCard(
                    label = "Add or edit your words from your phone",
                    detail = "Scan a QR code and type them on your phone",
                    checked = null,
                    leadingIcon = Icons.Default.QrCode2,
                    onClick = viewModel::startPhoneEditing,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    openPreset?.let { presetId ->
        MutePresetWordsDialog(
            presetId = presetId,
            words = presetWords[presetId].orEmpty(),
            allowedWords = style.muteFilterAllowedWords,
            presetEnabled = presetId in style.muteFilterPresets,
            onToggleWord = { word, muted -> viewModel.setWordMuted(word, muted) },
            onDismiss = { openPreset = null }
        )
    }

    if (phoneState.isActive) {
        Dialog(
            onDismissRequest = viewModel::stopPhoneEditing,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            QrCodeOverlay(
                qrBitmap = phoneState.qrCodeBitmap,
                serverUrl = phoneState.serverUrl,
                instruction = phoneState.error
                    ?: "Scan with your phone (on the same Wi-Fi), type your words one per line and tap Save.",
                onClose = viewModel::stopPhoneEditing
            )
        }
    }
}

@Composable
private fun MutePresetWordsDialog(
    presetId: String,
    words: List<String>,
    allowedWords: Set<String>,
    presetEnabled: Boolean,
    onToggleWord: (word: String, muted: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        firstFocus.requestFocusAfterFrames()
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = "${muteWordPresetLabel(presetId)} words",
        subtitle = if (presetEnabled) {
            "Ticked words are muted. Untick any you want to hear."
        } else {
            "This list is off, so none of these are muted until you switch it on."
        },
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
        ) {
            items(words, key = { it }) { word ->
                val muted = word.lowercase() !in allowedWords
                MuteWordCard(
                    label = word,
                    detail = null,
                    checked = muted,
                    onClick = { onToggleWord(word, !muted) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (word == words.first()) Modifier.focusRequester(firstFocus) else Modifier)
                )
            }
        }
    }
}

@Composable
private fun MuteWordCard(
    label: String,
    detail: String?,
    checked: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    Card(
        onClick = onClick,
        modifier = modifier.semantics {
            role = if (checked != null) Role.Checkbox else Role.Button
        },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val icon = leadingIcon ?: when (checked) {
                true -> Icons.Default.CheckBox
                false -> Icons.Default.CheckBoxOutlineBlank
                null -> null
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked == true) NuvioTheme.colors.Primary else NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail != null) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MuteWordIconCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Button
            contentDescription = label
        },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Box(modifier = Modifier.padding(NuvioTheme.spacing.lg), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NuvioTheme.colors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
