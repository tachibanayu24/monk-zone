package com.tachibanayu24.monkzone.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val rssiThreshold = settingsRepository.rssiThreshold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -70)

    val tempUnlockMinutes = settingsRepository.tempUnlockMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5)

    val overlayMessage = settingsRepository.overlayMessage
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_OVERLAY_MESSAGE
        )

    val escapePhrase = settingsRepository.escapePhrase
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_ESCAPE_PHRASE
        )

    val scanMode = settingsRepository.scanMode
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_SCAN_MODE
        )

    fun setRssiThreshold(value: Int) {
        viewModelScope.launch {
            settingsRepository.setRssiThreshold(value)
        }
    }

    fun setTempUnlockMinutes(value: Int) {
        viewModelScope.launch {
            settingsRepository.setTempUnlockMinutes(value)
        }
    }

    fun setOverlayMessage(message: String) {
        viewModelScope.launch {
            settingsRepository.setOverlayMessage(message)
        }
    }

    fun setEscapePhrase(phrase: String) {
        viewModelScope.launch {
            settingsRepository.setEscapePhrase(phrase)
        }
    }

    fun setScanMode(mode: Int) {
        viewModelScope.launch {
            settingsRepository.setScanMode(mode)
        }
    }
}
