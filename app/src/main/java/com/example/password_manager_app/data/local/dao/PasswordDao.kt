package com.example.password_manager_app.data.local.dao

import androidx.room.*
import com.example.password_manager_app.data.local.entity.PasswordEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface PasswordDao {
    @Query("SELECT * FROM password_entries WHERE userId = :userId ORDER BY isFavorite DESC, createdAt DESC")
    fun getAllPasswords(userId: Int): Flow<List<PasswordEntry>>

    @Query("SELECT * FROM password_entries WHERE id = :id AND userId = :userId")
    suspend fun getPasswordById(id: Int, userId: Int): PasswordEntry?

    @Query("""SELECT * FROM password_entries
        WHERE userId = :userId AND (title LIKE '%' || :query || '%'
           OR username LIKE '%' || :query || '%')
        ORDER BY isFavorite DESC, createdAt DESC""")
    fun searchPasswords(userId: Int, query: String): Flow<List<PasswordEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPassword(entry: PasswordEntry): Long

    @Update
    suspend fun updatePassword(entry: PasswordEntry)

    @Delete
    suspend fun deletePassword(entry: PasswordEntry)

    @Query("SELECT * FROM password_entries WHERE userId = :userId AND packageName = :pkg AND packageName != ''")
    suspend fun getByPackageName(userId: Int, pkg: String): List<PasswordEntry>

    @Query("""
        SELECT * FROM password_entries
        WHERE userId = :userId AND domain != ''
          AND (LOWER(:url) = LOWER(domain)
               OR LOWER(:url) LIKE '%.' || LOWER(domain))
    """)
    suspend fun getByDomain(userId: Int, url: String): List<PasswordEntry>

    @Query("SELECT * FROM password_entries WHERE userId = :userId ORDER BY title ASC")
    suspend fun getAllPasswordsList(userId: Int): List<PasswordEntry>

    @Query("UPDATE password_entries SET category = :newCategory WHERE category = :oldCategory AND userId = :userId")
    suspend fun updateCategoryName(userId: Int, oldCategory: String, newCategory: String)

    @Query("UPDATE password_entries SET category = :newCategory WHERE category = :oldCategory")
    suspend fun updateCategoryNameAllUsers(oldCategory: String, newCategory: String)

    @Query("SELECT COUNT(*) FROM password_entries WHERE category = :categoryName")
    suspend fun getPasswordCountByCategoryAllUsers(categoryName: String): Int

    @Query("SELECT * FROM password_entries WHERE userId = :userId AND domain = :domain AND username = :username LIMIT 1")
    suspend fun findByDomainAndUsername(userId: Int, domain: String, username: String): PasswordEntry?

    @Query("SELECT COUNT(*) FROM password_entries WHERE userId = :userId AND isWeak = 1")
    suspend fun getWeakCountForUser(userId: Int): Int

    @Query("SELECT COUNT(*) FROM password_entries WHERE userId = :userId AND isDuplicate = 1")
    suspend fun getDuplicateCountForUser(userId: Int): Int

    @Query("SELECT * FROM password_entries ORDER BY title ASC")
    suspend fun getSystemAllPasswordsList(): List<PasswordEntry>

    @Query("UPDATE password_entries SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Int, isFavorite: Boolean)

    @Query("SELECT COUNT(*) FROM password_entries")
    suspend fun getSystemPasswordCount(): Int

    @Query("SELECT COUNT(*) FROM password_entries WHERE isWeak = 1")
    suspend fun getSystemWeakCount(): Int

    @Query("SELECT COUNT(*) FROM password_entries WHERE isDuplicate = 1")
    suspend fun getSystemDuplicateCount(): Int
}