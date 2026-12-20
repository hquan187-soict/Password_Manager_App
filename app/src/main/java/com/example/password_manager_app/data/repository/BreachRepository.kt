package com.example.password_manager_app.data.repository

import com.example.password_manager_app.data.remote.BreachCheckResult
import com.example.password_manager_app.data.remote.HibpApiClient
import com.example.password_manager_app.utils.SHA1Helper

class BreachRepository(private val apiClient: HibpApiClient) {

    suspend fun checkPassword(password: String): BreachCheckResult {
        val hash = SHA1Helper.hash(password)
        val prefix = SHA1Helper.getPrefix(hash)
        val suffix = SHA1Helper.getSuffix(hash)

        return apiClient.fetchRange(prefix).fold(
            onSuccess = { entries ->
                val match = entries.find { it.first.equals(suffix, ignoreCase = true) }
                if (match != null) {
                    BreachCheckResult.Compromised(match.second)
                } else {
                    BreachCheckResult.Safe
                }
            },
            onFailure = { e ->
                BreachCheckResult.Error(e.message ?: "Unknown error")
            }
        )
    }
}
