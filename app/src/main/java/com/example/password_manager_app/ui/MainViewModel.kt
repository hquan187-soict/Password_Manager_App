package com.example.password_manager_app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.example.password_manager_app.data.local.entity.Category
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.data.remote.BreachCheckResult
import com.example.password_manager_app.data.repository.BreachRepository
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.data.repository.PasswordRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    application: Application,
    private val passwordRepo: PasswordRepository,
    private val categoryRepo: CategoryRepository,
    private val breachRepo: BreachRepository
) : AndroidViewModel(application) {

    private val userId: Int
        get() = com.example.password_manager_app.security.SessionManager.getCurrentUserId(getApplication())

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow("")
    private val _userId = MutableStateFlow(
        com.example.password_manager_app.security.SessionManager.getCurrentUserId(application)
    )

    val allPasswords: LiveData<List<PasswordEntry>> = combine(_searchQuery, _selectedCategory, _userId) { query, category, uid ->
        Triple(query, category, uid)
    }.flatMapLatest { (query, category, uid) ->
        val baseFlow = if (query.isBlank()) passwordRepo.getAllPasswords(uid)
        else passwordRepo.search(uid, query)
        if (category.isBlank()) baseFlow
        else baseFlow.map { list -> list.filter { it.category == category } }
    }.asLiveData()

    val allCategories: LiveData<List<Category>> = categoryRepo.allCategories.asLiveData()

    private val _currentPassword = MutableLiveData<PasswordEntry?>()
    val currentPassword: LiveData<PasswordEntry?> = _currentPassword

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun getSelectedCategory(): String = _selectedCategory.value

    fun loadPasswordById(id: Int) = viewModelScope.launch {
        _currentPassword.value = passwordRepo.getById(id, userId)
    }

    fun insert(entry: PasswordEntry) = viewModelScope.launch {
        val entryWithUser = entry.copy(userId = userId)
        passwordRepo.insert(entryWithUser)
    }

    fun update(entry: PasswordEntry) = viewModelScope.launch {
        if (entry.userId == userId) {
            passwordRepo.update(entry)
        }
    }

    fun delete(entry: PasswordEntry) = viewModelScope.launch {
        if (entry.userId == userId) {
            passwordRepo.delete(entry)
        }
    }

    fun insertCategory(category: Category) = viewModelScope.launch {
        categoryRepo.insertCategory(category)
    }

    // --- Breach check (HIBP k-Anonymity) ---

    private val _breachResult = MutableLiveData<BreachCheckResult>(BreachCheckResult.Idle)
    val breachResult: LiveData<BreachCheckResult> = _breachResult

    private var breachCheckJob: Job? = null

    fun checkPasswordBreach(password: String) {
        breachCheckJob?.cancel()
        if (password.isBlank()) {
            _breachResult.value = BreachCheckResult.Idle
            return
        }
        breachCheckJob = viewModelScope.launch {
            delay(500L)
            _breachResult.value = BreachCheckResult.Checking
            _breachResult.value = breachRepo.checkPassword(password)
        }
    }

    fun resetBreachCheck() {
        breachCheckJob?.cancel()
        _breachResult.value = BreachCheckResult.Idle
    }
}
