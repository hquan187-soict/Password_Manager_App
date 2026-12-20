package com.example.password_manager_app.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.password_manager_app.data.repository.BreachRepository
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.data.repository.PasswordRepository

// Required because MainViewModel has a custom constructor — default Factory cannot handle it
class MainViewModelFactory(
    private val application: Application,
    private val passwordRepo: PasswordRepository,
    private val categoryRepo: CategoryRepository,
    private val breachRepo: BreachRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(application, passwordRepo, categoryRepo, breachRepo) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
