package com.example.password_manager_app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.password_manager_app.data.local.entity.User

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: User): Long

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getUserByUsername(username: String): User?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: Int): User?

    @Query("SELECT COUNT(*) FROM users")
    suspend fun getUserCount(): Int

    @Query("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'")
    suspend fun getAdminCount(): Int

    @androidx.room.Update
    suspend fun updateUser(user: User)

    @Query("SELECT * FROM users ORDER BY username ASC")
    fun getAllUsers(): kotlinx.coroutines.flow.Flow<List<User>>

    @androidx.room.Delete
    suspend fun deleteUser(user: User)

    @Query("SELECT * FROM users ORDER BY username ASC")
    suspend fun getAllUsersList(): List<User>
}
