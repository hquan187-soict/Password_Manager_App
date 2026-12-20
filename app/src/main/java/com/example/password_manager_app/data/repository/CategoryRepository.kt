package com.example.password_manager_app.data.repository

import com.example.password_manager_app.data.local.dao.CategoryDao
import com.example.password_manager_app.data.local.entity.Category
import kotlinx.coroutines.flow.Flow

class CategoryRepository(private val dao: CategoryDao) {
    val allCategories: Flow<List<Category>> = dao.getAllCategories()

    suspend fun insertCategory(category: Category) = dao.insertCategory(category)

    suspend fun updateCategory(category: Category) = dao.updateCategory(category)

    suspend fun deleteCategory(category: Category) = dao.deleteCategory(category)

    suspend fun getAllCategoriesList(): List<Category> = dao.getAllCategoriesList()

    suspend fun getPasswordCountByCategory(categoryName: String, userId: Int): Int =
        dao.getPasswordCountByCategory(categoryName, userId)
}
