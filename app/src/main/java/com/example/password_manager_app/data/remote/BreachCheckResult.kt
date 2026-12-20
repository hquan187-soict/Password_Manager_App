package com.example.password_manager_app.data.remote

sealed class BreachCheckResult {
    data object Idle : BreachCheckResult()
    data object Checking : BreachCheckResult()
    data object Safe : BreachCheckResult()
    data class Compromised(val count: Int) : BreachCheckResult()
    data class Error(val message: String) : BreachCheckResult()
}
