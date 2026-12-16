package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "inspected_repos")
data class InspectedRepoEntity(
    @PrimaryKey val fullName: String,
    val owner: String,
    val repoName: String,
    val ownerAvatarUrl: String,
    val htmlUrl: String,
    val description: String,
    val defaultBranch: String,
    val primaryLanguage: String,
    val stars: Int,
    val sizeKb: Int,
    val verdictCode: String,
    val frameworkCode: String,
    val frameworkLabelAr: String,
    val summaryAr: String,
    val reasonsSerialized: String,
    val checksSerialized: String,
    val releaseApksSerialized: String,
    val workflowYaml: String,
    val existingWorkflowPath: String?,
    val inspectedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "build_jobs")
data class BuildJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceRepoFullName: String,
    val buildRepoOwner: String,
    val buildRepoName: String,
    val branch: String,
    val workflowFileName: String,
    val runId: Long,
    val status: String,
    val conclusion: String?,
    val htmlUrl: String,
    val artifactId: Long?,
    val artifactName: String?,
    val artifactSizeBytes: Long?,
    val artifactDownloadUrl: String?,
    val frameworkLabelAr: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
