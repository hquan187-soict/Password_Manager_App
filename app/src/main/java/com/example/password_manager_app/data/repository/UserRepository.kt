package com.example.password_manager_app.data.repository

import com.example.password_manager_app.data.local.dao.UserDao
import com.example.password_manager_app.data.local.entity.User

class UserRepository(private val dao: UserDao) {
    suspend fun insertUser(user: User): Long = dao.insertUser(user)
    suspend fun getUserByUsername(username: String): User? = dao.getUserByUsername(username)
    suspend fun getUserById(id: Int): User? = dao.getUserById(id)
    suspend fun getUserCount(): Int = dao.getUserCount()
    suspend fun getAdminCount(): Int = dao.getAdminCount()
    suspend fun updateUser(user: User) = dao.updateUser(user)
    fun getAllUsers(): kotlinx.coroutines.flow.Flow<List<User>> = dao.getAllUsers()
    suspend fun deleteUser(user: User) = dao.deleteUser(user)
    suspend fun getAllUsersList(): List<User> = dao.getAllUsersList()
}
