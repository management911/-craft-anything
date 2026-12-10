package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CraftProjectDao {
    @Query("SELECT * FROM craft_projects ORDER BY updatedAt DESC")
    fun observeAllProjects(): Flow<List<CraftProjectEntity>>

    @Query("SELECT * FROM craft_projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): CraftProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: CraftProjectEntity)

    @Query("DELETE FROM craft_projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)
}
