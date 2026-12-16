package com.example.domain

import com.squareup.moshi.JsonClass

enum class ConvertVerdict(val code: String) {
    CONVERTIBLE("CONVERTIBLE"),
    WEB_WRAPPABLE("WEB_WRAPPABLE"),
    NOT_CONVERTIBLE("NOT_CONVERTIBLE");

    companion object {
        fun fromCode(code: String): ConvertVerdict =
            entries.firstOrNull { it.code == code } ?: NOT_CONVERTIBLE
    }
}

enum class ProjectFramework(val code: String, val labelAr: String) {
    ANDROID_GRADLE("ANDROID_GRADLE", "Android أصلي (Gradle / Kotlin / Java)"),
    FLUTTER("FLUTTER", "Flutter (متعدد المنصات مع دعم Android)"),
    REACT_NATIVE("REACT_NATIVE", "React Native / Expo (Android)"),
    CAPACITOR_IONIC("CAPACITOR_IONIC", "Capacitor / Ionic (Android)"),
    CORDOVA("CORDOVA", "Apache Cordova (Android)"),
    WEB_FRONTEND("WEB_FRONTEND", "تطبيق ويب (HTML / JS / Frontend)"),
    IOS_ONLY("IOS_ONLY", "تطبيق iOS فقط (Swift / Xcode)"),
    PYTHON("PYTHON", "مشروع Python"),
    BACKEND_CLI("BACKEND_CLI", "مشروع خادم أو أداة سطر أوامر"),
    DOCS_ONLY("DOCS_ONLY", "توثيق أو ملفات نصية فقط"),
    UNKNOWN("UNKNOWN", "هيكل مشروع غير مدعوم لأندرويد");

    companion object {
        fun fromCode(code: String): ProjectFramework =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class CheckStatus {
    PASS,
    WARN,
    FAIL
}

@JsonClass(generateAdapter = true)
data class DiagnosticCheck(
    val titleAr: String,
    val detailAr: String,
    val status: CheckStatus,
    val matchedPath: String? = null
)

@JsonClass(generateAdapter = true)
data class ReleaseApkAsset(
    val tagName: String,
    val assetName: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val downloadCount: Int
)

data class ParsedGitHubRepo(
    val owner: String,
    val repo: String
) {
    val fullName: String get() = "$owner/$repo"
}

data class RepoInspectionReport(
    val fullName: String,
    val owner: String,
    val repoName: String,
    val ownerAvatarUrl: String,
    val htmlUrl: String,
    val description: String,
    val defaultBranch: String,
    val primaryLanguage: String,
    val stars: Int,
    val sizeKb: Int,
    val verdict: ConvertVerdict,
    val framework: ProjectFramework,
    val frameworkLabelAr: String,
    val summaryAr: String,
    val reasonsAr: List<String>,
    val checks: List<DiagnosticCheck>,
    val releaseApks: List<ReleaseApkAsset>,
    val workflowYaml: String,
    val existingWorkflowPath: String?,
    val inspectedAt: Long
)

data class CloudBuildJob(
    val id: Long,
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
    val createdAt: Long,
    val updatedAt: Long
) {
    val isFinished: Boolean get() = status.equals("completed", ignoreCase = true)
    val isSuccess: Boolean get() = isFinished && conclusion.equals("success", ignoreCase = true)
    val isFailed: Boolean
        get() = isFinished && conclusion != null && !conclusion.equals("success", ignoreCase = true)
}

data class SampleRepoSuggestion(
    val labelAr: String,
    val repoSlug: String,
    val tagAr: String
)

data class GeneratedAndroidFile(
    val path: String,
    val content: String
)

data class GeneratedAndroidPort(
    val sourceRepoFullName: String,
    val appName: String,
    val packageName: String,
    val conceptSummaryAr: String,
    val mappedFeaturesAr: List<String>,
    val architectureNotesAr: String,
    val analyzedSourcePaths: List<String>,
    val files: List<GeneratedAndroidFile>
)

