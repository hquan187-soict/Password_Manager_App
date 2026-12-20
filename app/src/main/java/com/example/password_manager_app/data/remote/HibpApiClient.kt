package com.example.password_manager_app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class HibpApiClient {

    companion object {
        val sharedClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val client = sharedClient

    suspend fun fetchRange(prefix: String): Result<List<Pair<String, Int>>> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://api.pwnedpasswords.com/range/$prefix")
                    .header("User-Agent", "PasswordManagerApp/1.0")
                    .header("Add-Padding", "true")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }

                val body = response.body?.string()
                    ?: return@withContext Result.failure(Exception("Empty response"))

                val entries = body.trim().lines().mapNotNull { line ->
                    val parts = line.split(":")
                    if (parts.size == 2) {
                        val suffix = parts[0].trim()
                        val count = parts[1].trim().toIntOrNull() ?: 0
                        if (count > 0) Pair(suffix, count) else null
                    } else null
                }

                Result.success(entries)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
