package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class GitHubOwnerDto(
    @Json(name = "login") val login: String = "",
    @Json(name = "avatar_url") val avatarUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubLicenseDto(
    @Json(name = "spdx_id") val spdxId: String? = null,
    @Json(name = "name") val name: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "default_branch") val defaultBranch: String = "main",
    @Json(name = "language") val language: String? = null,
    @Json(name = "stargazers_count") val stargazersCount: Int = 0,
    @Json(name = "forks_count") val forksCount: Int = 0,
    @Json(name = "size") val sizeKb: Int = 0,
    @Json(name = "private") val isPrivate: Boolean = false,
    @Json(name = "license") val license: GitHubLicenseDto? = null,
    @Json(name = "owner") val owner: GitHubOwnerDto = GitHubOwnerDto()
)

@JsonClass(generateAdapter = true)
data class GitHubTreeItemDto(
    @Json(name = "path") val path: String = "",
    @Json(name = "type") val type: String = "",
    @Json(name = "size") val size: Long? = null
)

@JsonClass(generateAdapter = true)
data class GitHubTreeResponseDto(
    @Json(name = "sha") val sha: String = "",
    @Json(name = "truncated") val truncated: Boolean = false,
    @Json(name = "tree") val tree: List<GitHubTreeItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseAssetDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String = "",
    @Json(name = "size") val sizeBytes: Long = 0L,
    @Json(name = "download_count") val downloadCount: Int = 0,
    @Json(name = "browser_download_url") val browserDownloadUrl: String = "",
    @Json(name = "content_type") val contentType: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "tag_name") val tagName: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "published_at") val publishedAt: String? = null,
    @Json(name = "assets") val assets: List<GitHubReleaseAssetDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String = "",
    @Json(name = "path") val path: String = "",
    @Json(name = "state") val state: String = "",
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflows") val workflows: List<GitHubWorkflowDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    @Json(name = "login") val login: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubFileContentDto(
    @Json(name = "sha") val sha: String = "",
    @Json(name = "path") val path: String = "",
    @Json(name = "content") val content: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "size") val size: Long = 0L
)

@JsonClass(generateAdapter = true)
data class GitHubDirectoryEntryDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "path") val path: String = "",
    @Json(name = "type") val type: String = "",
    @Json(name = "size") val size: Long = 0L
)

@JsonClass(generateAdapter = true)
data class CreateRepoRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String,
    @Json(name = "private") val isPrivate: Boolean = false,
    @Json(name = "auto_init") val autoInit: Boolean = true
)

@JsonClass(generateAdapter = true)
data class PutFileRequestDto(
    @Json(name = "message") val message: String,
    @Json(name = "content") val contentBase64: String,
    @Json(name = "branch") val branch: String,
    @Json(name = "sha") val sha: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowDispatchRequestDto(
    @Json(name = "ref") val ref: String
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowRunDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "conclusion") val conclusion: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null,
    @Json(name = "run_number") val runNumber: Int = 0
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowRunsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflow_runs") val workflowRuns: List<GitHubWorkflowRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubArtifactDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String = "",
    @Json(name = "size_in_bytes") val sizeInBytes: Long = 0L,
    @Json(name = "archive_download_url") val archiveDownloadUrl: String = "",
    @Json(name = "expired") val expired: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GitHubArtifactsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "artifacts") val artifacts: List<GitHubArtifactDto> = emptyList()
)
