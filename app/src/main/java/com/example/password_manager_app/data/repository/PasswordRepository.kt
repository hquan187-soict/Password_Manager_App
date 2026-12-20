package com.example.password_manager_app.data.repository

import com.example.password_manager_app.data.local.dao.PasswordDao
import com.example.password_manager_app.data.local.entity.PasswordEntry
import kotlinx.coroutines.flow.Flow

class PasswordRepository(private val dao: PasswordDao) {
    fun getAllPasswords(userId: Int): Flow<List<PasswordEntry>> = dao.getAllPasswords(userId)
    suspend fun insert(entry: PasswordEntry) = dao.insertPassword(entry)
    suspend fun update(entry: PasswordEntry) = dao.updatePassword(entry)
    suspend fun delete(entry: PasswordEntry) = dao.deletePassword(entry)
    suspend fun getById(id: Int, userId: Int): PasswordEntry? = dao.getPasswordById(id, userId)
    fun search(userId: Int, query: String): Flow<List<PasswordEntry>> = dao.searchPasswords(userId, query)
    suspend fun getAllPasswordsList(userId: Int): List<PasswordEntry> = dao.getAllPasswordsList(userId)
    suspend fun updateCategoryName(userId: Int, oldCategory: String, newCategory: String) =
        dao.updateCategoryName(userId, oldCategory, newCategory)
    suspend fun findByDomainAndUsername(userId: Int, domain: String, username: String): PasswordEntry? =
        dao.findByDomainAndUsername(userId, domain, username)
    suspend fun getWeakCountForUser(userId: Int): Int = dao.getWeakCountForUser(userId)
    suspend fun getDuplicateCountForUser(userId: Int): Int = dao.getDuplicateCountForUser(userId)
    suspend fun getSystemAllPasswordsList(): List<PasswordEntry> = dao.getSystemAllPasswordsList()
    suspend fun updateCategoryNameAllUsers(oldCategory: String, newCategory: String) =
        dao.updateCategoryNameAllUsers(oldCategory, newCategory)
    suspend fun getPasswordCountByCategoryAllUsers(categoryName: String): Int =
        dao.getPasswordCountByCategoryAllUsers(categoryName)
}