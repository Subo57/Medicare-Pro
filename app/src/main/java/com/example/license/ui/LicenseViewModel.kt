package com.example.license.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.license.data.LicenseApiFactory
import com.example.license.data.LicenseCryptoStore
import com.example.license.data.LicenseDeviceIdProvider
import com.example.license.data.LicenseEntitlement
import com.example.license.data.LicenseRepository
import com.example.license.data.LicenseVerifyResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LicenseUiState(
    val entitlement: LicenseEntitlement = LicenseEntitlement.Checking,
    val serverBaseUrl: String = "",
    val isActivating: Boolean = false,
    val isRefreshing: Boolean = false,
    val actionError: String? = null,
    val actionSuccess: String? = null
)

class LicenseViewModel(
    private val repository: LicenseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LicenseUiState())
    val uiState: StateFlow<LicenseUiState> = _uiState.asStateFlow()

    init {
        evaluateCachedThenReverifySilently()
    }

    private fun evaluateCachedThenReverifySilently() {
        val cached = repository.evaluateCachedEntitlement()
        val serverUrl = repository.getServerBaseUrl()
        _uiState.value = LicenseUiState(
            entitlement = cached,
            serverBaseUrl = serverUrl
        )
        val storedKey = repository.getStoredLicenseKey()
        if (storedKey.isNotBlank() && serverUrl.isNotBlank()) {
            viewModelScope.launch {
                reverifyInBackground(storedKey, cached)
            }
        }
    }

    private suspend fun reverifyInBackground(storedKey: String, currentEntitlement: LicenseEntitlement) {
        when (val result = repository.verifyOnline(storedKey)) {
            is LicenseVerifyResult.Valid -> {
                _uiState.update {
                    it.copy(
                        entitlement = result.entitlement,
                        serverBaseUrl = repository.getServerBaseUrl(),
                        actionError = null
                    )
                }
            }
            is LicenseVerifyResult.Rejected -> {
                // Immediately lock on explicit revocation/expiry/device-limit failure.
                _uiState.update {
                    it.copy(
                        entitlement = LicenseEntitlement.Locked(
                            reasonCode = result.reasonCode,
                            message = result.message,
                            storedLicenseKey = repository.getStoredLicenseKey()
                        ),
                        actionError = result.message
                    )
                }
            }
            is LicenseVerifyResult.TransientError -> {
                // Keep valid cached entitlement unlocked with a subtle warning; only surface error if already locked.
                if (currentEntitlement is LicenseEntitlement.Unlocked) {
                    _uiState.update {
                        it.copy(
                            entitlement = currentEntitlement.copy(
                                isOfflineGrace = true,
                                backgroundWarning = result.message
                            )
                        )
                    }
                } else {
                    val refreshedCache = repository.evaluateCachedEntitlement()
                    if (refreshedCache is LicenseEntitlement.Locked) {
                        _uiState.update {
                            it.copy(
                                entitlement = refreshedCache.copy(isTransientError = true)
                            )
                        }
                    }
                }
            }
        }
    }

    fun activateLicense(rawKey: String, serverUrlInput: String? = null) {
        val trimmedServer = serverUrlInput?.trim()
        if (!trimmedServer.isNullOrEmpty()) {
            val normalized = LicenseApiFactory.normalizeAndValidateBaseUrl(trimmedServer)
            if (normalized == null) {
                _uiState.update {
                    it.copy(actionError = "Please enter a valid HTTPS verification server URL (e.g. https://license.yourdomain.com).")
                }
                return
            }
            repository.saveServerBaseUrl(normalized)
            _uiState.update { it.copy(serverBaseUrl = normalized) }
        }

        val formattedKey = LicenseRepository.formatLicenseKey(rawKey)
        if (formattedKey.length < 4) {
            _uiState.update { it.copy(actionError = "Please enter a valid license key.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isActivating = true, actionError = null, actionSuccess = null) }
            when (val result = repository.verifyOnline(formattedKey, trimmedServer)) {
                is LicenseVerifyResult.Valid -> {
                    _uiState.update {
                        it.copy(
                            entitlement = result.entitlement,
                            serverBaseUrl = repository.getServerBaseUrl(),
                            isActivating = false,
                            actionError = null,
                            actionSuccess = "License activated successfully."
                        )
                    }
                }
                is LicenseVerifyResult.Rejected -> {
                    _uiState.update {
                        it.copy(
                            entitlement = LicenseEntitlement.Locked(
                                reasonCode = result.reasonCode,
                                message = result.message,
                                storedLicenseKey = repository.getStoredLicenseKey()
                            ),
                            isActivating = false,
                            actionError = result.message
                        )
                    }
                }
                is LicenseVerifyResult.TransientError -> {
                    _uiState.update {
                        it.copy(
                            isActivating = false,
                            actionError = result.message
                        )
                    }
                }
            }
        }
    }

    fun refreshStatus(candidateKey: String? = null, serverUrlInput: String? = null) {
        val keyToCheck = candidateKey?.takeIf { it.isNotBlank() } ?: repository.getStoredLicenseKey()
        if (keyToCheck.isBlank()) {
            _uiState.update {
                it.copy(actionError = "Enter your license key first, then tap Activate License.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, actionError = null, actionSuccess = null) }
            val result = repository.verifyOnline(keyToCheck, serverUrlInput?.takeIf { it.isNotBlank() })
            when (result) {
                is LicenseVerifyResult.Valid -> {
                    _uiState.update {
                        it.copy(
                            entitlement = result.entitlement,
                            serverBaseUrl = repository.getServerBaseUrl(),
                            isRefreshing = false,
                            actionError = null,
                            actionSuccess = "License status verified online."
                        )
                    }
                }
                is LicenseVerifyResult.Rejected -> {
                    _uiState.update {
                        it.copy(
                            entitlement = LicenseEntitlement.Locked(
                                reasonCode = result.reasonCode,
                                message = result.message,
                                storedLicenseKey = repository.getStoredLicenseKey()
                            ),
                            isRefreshing = false,
                            actionError = result.message
                        )
                    }
                }
                is LicenseVerifyResult.TransientError -> {
                    val current = _uiState.value.entitlement
                    _uiState.update {
                        it.copy(
                            entitlement = if (current is LicenseEntitlement.Unlocked) {
                                current.copy(backgroundWarning = result.message)
                            } else {
                                current
                            },
                            isRefreshing = false,
                            actionError = result.message
                        )
                    }
                }
            }
        }
    }

    fun saveServerBaseUrl(rawUrl: String): Boolean {
        val normalized = repository.saveServerBaseUrl(rawUrl)
        if (normalized == null) {
            _uiState.update { it.copy(actionError = "Server URL must be a valid HTTPS address.") }
            return false
        }
        _uiState.update { it.copy(serverBaseUrl = normalized, actionError = null, actionSuccess = "Server URL saved.") }
        return true
    }

    fun deactivateLicense() {
        repository.deactivateAndClearKey()
        _uiState.update {
            it.copy(
                entitlement = LicenseEntitlement.Locked(
                    reasonCode = LicenseRepository.REASON_UNLICENSED,
                    message = "License removed from this device. Enter a key to activate again."
                ),
                actionError = null,
                actionSuccess = "License deactivated on this device."
            )
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(actionError = null, actionSuccess = null) }
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val appContext = context.applicationContext
            val store = LicenseCryptoStore(appContext)
            val repo = LicenseRepository(
                store = store,
                deviceHashProvider = { LicenseDeviceIdProvider.computeDeviceHash(appContext) }
            )
            return LicenseViewModel(repo) as T
        }
    }
}
