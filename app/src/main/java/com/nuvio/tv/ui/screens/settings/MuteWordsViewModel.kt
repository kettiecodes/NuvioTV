package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.MuteWordsServer
import com.nuvio.tv.core.util.readAppLogoBytes
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.ui.screens.player.MuteWordPresets
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class MuteWordsPhoneState(
    val isActive: Boolean = false,
    val qrCodeBitmap: Bitmap? = null,
    val serverUrl: String? = null,
    val error: String? = null
)

@HiltViewModel
class MuteWordsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playerSettingsDataStore: PlayerSettingsDataStore
) : ViewModel() {

    private val logoBytes: ByteArray? by lazy { context.readAppLogoBytes() }

    private val mutablePresetWords = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** Words of each built-in list, by preset id. */
    val presetWords: StateFlow<Map<String, List<String>>> = mutablePresetWords.asStateFlow()

    private val customWords: StateFlow<List<String>> = playerSettingsDataStore.playerSettings
        .map { it.subtitleStyle.muteFilterCustomWords }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val mutablePhoneState = MutableStateFlow(MuteWordsPhoneState())
    val phoneState: StateFlow<MuteWordsPhoneState> = mutablePhoneState.asStateFlow()
    private var server: MuteWordsServer? = null

    init {
        viewModelScope.launch {
            mutablePresetWords.value = withContext(Dispatchers.IO) { MuteWordPresets.load(context) }
        }
    }

    fun setPresetEnabled(presetId: String, enabled: Boolean) {
        viewModelScope.launch { playerSettingsDataStore.setMuteFilterPresetEnabled(presetId, enabled) }
    }

    fun setWordMuted(word: String, muted: Boolean) {
        viewModelScope.launch { playerSettingsDataStore.setMuteFilterWordAllowed(word, allowed = !muted) }
    }

    fun removeCustomWord(word: String) {
        viewModelScope.launch {
            playerSettingsDataStore.setMuteFilterCustomWords(customWords.value.filterNot { it == word })
        }
    }

    fun startPhoneEditing() {
        stopServer()
        val ip = DeviceIpAddress.get(context)
        if (ip == null) {
            showPhoneError(R.string.error_network_required)
            return
        }
        val startedServer = MuteWordsServer.startOnAvailablePort(
            context = context,
            currentWords = { customWords.value },
            onWordsSaved = { words ->
                viewModelScope.launch { playerSettingsDataStore.setMuteFilterCustomWords(words) }
            },
            logoProvider = { logoBytes }
        )
        if (startedServer == null) {
            showPhoneError(R.string.error_server_ports_unavailable)
            return
        }
        server = startedServer
        val url = "http://$ip:${startedServer.listeningPort}"
        mutablePhoneState.value = MuteWordsPhoneState(
            isActive = true,
            qrCodeBitmap = QrCodeGenerator.generate(url, 512),
            serverUrl = url
        )
    }

    fun stopPhoneEditing() {
        stopServer()
        mutablePhoneState.value = MuteWordsPhoneState()
    }

    private fun showPhoneError(message: Int) {
        mutablePhoneState.value = MuteWordsPhoneState(
            isActive = true,
            error = context.withAppLocale().getString(message)
        )
    }

    private fun stopServer() {
        server?.stop()
        server = null
    }

    override fun onCleared() {
        stopServer()
        super.onCleared()
    }
}
