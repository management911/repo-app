package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RepoDao {

    @Query("SELECT * FROM inspected_repos ORDER BY inspectedAt DESC")
    fun observeInspectedRepos(): Flow<List<InspectedRepoEntity>>

    @Query("SELECT * FROM inspected_repos WHERE fullName = :fullName LIMIT 1")
    suspend fun getInspectedRepo(fullName: String): InspectedRepoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInspectedRepo(entity: InspectedRepoEntity)

    @Query("DELETE FROM inspected_repos WHERE fullName = :fullName")
    suspend fun deleteInspectedRepo(fullName: String)

    @Query("DELETE FROM inspected_repos")
    suspend fun clearAllInspectedRepos()

    @Query("SELECT * FROM build_jobs ORDER BY createdAt DESC")
    fun observeBuildJobs(): Flow<List<BuildJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBuildJob(job: BuildJobEntity): Long

    @Update
    suspend fun updateBuildJob(job: BuildJobEntity)

    @Query("DELETE FROM build_jobs WHERE id = :id")
    suspend fun deleteBuildJob(id: Long)
}
