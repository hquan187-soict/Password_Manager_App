package com.example.password_manager_app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.password_manager_app.security.AppPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed class LoginUiState {
    data object Idle : LoginUiState()
    data class DelayActive(val remainingSeconds: Int) : LoginUiState()
    data class LockedOut(val remainingSeconds: Int) : LoginUiState()
}

class LoginViewModel(private val appPreferences: AppPreferences) : ViewModel() {

    private val _uiState = MutableStateFlow<LoginUiState>(LoginUiState.Idle)
    val uiState: StateFlow<LoginUiState> = _uiState

    private var countdownJob: Job? = null

    fun checkInitialState() {
        val lockoutMs = appPreferences.getLockoutRemainingMs()
        if (lockoutMs > 0) {
            startLockoutCountdown(lockoutMs)
            return
        }
        val delayMs = appPreferences.getProgressiveDelayMs()
        if (delayMs > 0) {
            startDelayCountdown(delayMs)
        }
    }

    fun onLoginFailed() {
        appPreferences.incrementFailedAttempts()

        val lockoutMs = appPreferences.getLockoutRemainingMs()
        if (lockoutMs > 0) {
            startLockoutCountdown(lockoutMs)
            return
        }

        val delayMs = appPreferences.getProgressiveDelayMs()
        if (delayMs > 0) {
            startDelayCountdown(delayMs)
        }
    }

    fun onLoginSuccess() {
        countdownJob?.cancel()
        appPreferences.resetFailedAttempts()
        _uiState.value = LoginUiState.Idle
    }

    fun getRemainingAttempts(): Int {
        return AppPreferences.MAX_FAILED_ATTEMPTS - appPreferences.getFailedAttempts()
    }

    private fun startDelayCountdown(totalMs: Long) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            var remaining = (totalMs / 1000).toInt()
            while (remaining > 0) {
                _uiState.value = LoginUiState.DelayActive(remaining)
                delay(1000L)
                remaining--
            }
            _uiState.value = LoginUiState.Idle
        }
    }

    private fun startLockoutCountdown(totalMs: Long) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            var remaining = (totalMs / 1000).toInt()
            while (remaining > 0) {
                _uiState.value = LoginUiState.LockedOut(remaining)
                delay(1000L)
                remaining--
            }
            appPreferences.resetFailedAttempts()
            _uiState.value = LoginUiState.Idle
        }
    }
}
