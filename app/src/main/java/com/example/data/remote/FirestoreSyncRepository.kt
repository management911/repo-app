package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.domain.CloudBuildJob
import com.example.domain.ConvertVerdict
import com.example.domain.ProjectFramework
import com.example.domain.RepoInspectionReport
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

@Keep
@IgnoreExtraProperties
data class FirestoreInspectedRepo(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val owner: String = "",
    val repoName: String = "",
    val ownerAvatarUrl: String = "",
    val htmlUrl: String = "",
    val description: String = "",
    val defaultBranch: String = "main",
    val primaryLanguage: String = "",
    val stars: Long = 0L,
    val sizeKb: Long = 0L,
    val verdictCode: String = "NOT_CONVERTIBLE",
    val frameworkCode: String = "UNKNOWN",
    val frameworkLabelAr: String = "",
    val summaryAr: String = "",
    val reasonsAr: List<String> = emptyList(),
    val inspectedAt: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreBuildJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceRepoFullName: String = "",
    val buildRepoOwner: String = "",
    val buildRepoName: String = "",
    val branch: String = "main",
    val workflowFileName: String = "repo2apk-build.yml",
    val runId: Long = 0L,
    val status: String = "queued",
    val conclusion: String? = null,
    val htmlUrl: String = "",
    val artifactId: Long? = null,
    val artifactName: String? = null,
    val artifactSizeBytes: Long? = null,
    val artifactDownloadUrl: String? = null,
    val frameworkLabelAr: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class FirestoreSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    // Convenience constructor using the mandatory named Firestore database ID
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeInspectedRepos(userId: String): Flow<List<RepoInspectionReport>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/inspected_repos"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("inspected_repos")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreInspectedRepo::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .sortedByDescending { it.inspectedAt }
                        .map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBuildJobs(userId: String): Flow<List<CloudBuildJob>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/build_jobs"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("build_jobs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreBuildJob::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .sortedByDescending { (it.updatedAt ?: it.createdAt ?: Timestamp(0, 0)).seconds }
                        .map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertInspectedRepo(report: RepoInspectionReport): Result<Unit> {
        var docPath = "users/unauthenticated/inspected_repos"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId(report.fullName)
            val docRef = db.collection("users")
                .document(uid)
                .collection("inspected_repos")
                .document(docId)
            docPath = docRef.path

            val boundedReasons = report.reasonsAr.take(15).map { it.take(300) }
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mutableMapOf<String, Any?>(
                    "ownerAvatarUrl" to report.ownerAvatarUrl.take(500).ifBlank { null },
                    "htmlUrl" to report.htmlUrl.ifBlank { "https://github.com/${report.fullName}" }.take(500),
                    "description" to report.description.take(2000).ifBlank { null },
                    "defaultBranch" to report.defaultBranch.ifBlank { "main" }.take(120),
                    "primaryLanguage" to report.primaryLanguage.take(80),
                    "stars" to report.stars.coerceIn(0, 100_000_000).toLong(),
                    "sizeKb" to report.sizeKb.coerceIn(0, 100_000_000).toLong(),
                    "verdictCode" to report.verdict.code,
                    "frameworkCode" to report.framework.code.take(60),
                    "frameworkLabelAr" to report.frameworkLabelAr.ifBlank { report.framework.code }.take(200),
                    "summaryAr" to report.summaryAr.ifBlank { report.fullName }.take(2000),
                    "reasonsAr" to boundedReasons,
                    "inspectedAt" to report.inspectedAt.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "fullName" to report.fullName.take(200),
                    "owner" to report.owner.ifBlank { "unknown" }.take(100),
                    "repoName" to report.repoName.ifBlank { "repo" }.take(120),
                    "ownerAvatarUrl" to report.ownerAvatarUrl.take(500).ifBlank { null },
                    "htmlUrl" to report.htmlUrl.ifBlank { "https://github.com/${report.fullName}" }.take(500),
                    "description" to report.description.take(2000).ifBlank { null },
                    "defaultBranch" to report.defaultBranch.ifBlank { "main" }.take(120),
                    "primaryLanguage" to report.primaryLanguage.take(80),
                    "stars" to report.stars.coerceIn(0, 100_000_000).toLong(),
                    "sizeKb" to report.sizeKb.coerceIn(0, 100_000_000).toLong(),
                    "verdictCode" to report.verdict.code,
                    "frameworkCode" to report.framework.code.take(60),
                    "frameworkLabelAr" to report.frameworkLabelAr.ifBlank { report.framework.code }.take(200),
                    "summaryAr" to report.summaryAr.ifBlank { report.fullName }.take(2000),
                    "reasonsAr" to boundedReasons,
                    "inspectedAt" to report.inspectedAt.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteInspectedRepo(fullName: String): Result<Unit> {
        var docPath = "users/unauthenticated/inspected_repos"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId(fullName)
            val docRef = db.collection("users")
                .document(uid)
                .collection("inspected_repos")
                .document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllInspectedRepos(): Result<Unit> {
        var collectionPath = "users/unauthenticated/inspected_repos"
        return try {
            val uid = requireUserId()
            collectionPath = "users/$uid/inspected_repos"
            val snap = db.collection("users")
                .document(uid)
                .collection("inspected_repos")
                .get()
                .await()
            if (!snap.isEmpty) {
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, collectionPath)
            Result.failure(e)
        }
    }

    suspend fun upsertBuildJob(job: CloudBuildJob): Result<Unit> {
        var docPath = "users/unauthenticated/build_jobs"
        return try {
            val uid = requireUserId()
            val docId = buildJobDocId(job)
            val docRef = db.collection("users")
                .document(uid)
                .collection("build_jobs")
                .document(docId)
            docPath = docRef.path

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mutableMapOf<String, Any?>(
                    "runId" to job.runId.coerceAtLeast(0L),
                    "status" to job.status.ifBlank { "queued" }.take(40),
                    "conclusion" to job.conclusion?.take(40)?.ifBlank { null },
                    "htmlUrl" to job.htmlUrl.ifBlank {
                        "https://github.com/${job.buildRepoOwner}/${job.buildRepoName}/actions"
                    }.take(500),
                    "artifactId" to job.artifactId?.coerceAtLeast(0L),
                    "artifactName" to job.artifactName?.take(200)?.ifBlank { null },
                    "artifactSizeBytes" to job.artifactSizeBytes?.coerceAtLeast(0L),
                    "artifactDownloadUrl" to job.artifactDownloadUrl?.take(600)?.ifBlank { null },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "sourceRepoFullName" to job.sourceRepoFullName.ifBlank { job.buildRepoName }.take(220),
                    "buildRepoOwner" to job.buildRepoOwner.ifBlank { "owner" }.take(100),
                    "buildRepoName" to job.buildRepoName.ifBlank { "repo" }.take(120),
                    "branch" to job.branch.ifBlank { "main" }.take(120),
                    "workflowFileName" to job.workflowFileName.ifBlank { "repo2apk-build.yml" }.take(120),
                    "runId" to job.runId.coerceAtLeast(0L),
                    "status" to job.status.ifBlank { "queued" }.take(40),
                    "conclusion" to job.conclusion?.take(40)?.ifBlank { null },
                    "htmlUrl" to job.htmlUrl.ifBlank {
                        "https://github.com/${job.buildRepoOwner}/${job.buildRepoName}/actions"
                    }.take(500),
                    "artifactId" to job.artifactId?.coerceAtLeast(0L),
                    "artifactName" to job.artifactName?.take(200)?.ifBlank { null },
                    "artifactSizeBytes" to job.artifactSizeBytes?.coerceAtLeast(0L),
                    "artifactDownloadUrl" to job.artifactDownloadUrl?.take(600)?.ifBlank { null },
                    "frameworkLabelAr" to job.frameworkLabelAr.ifBlank { "Android" }.take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBuildJob(job: CloudBuildJob): Result<Unit> {
        var docPath = "users/unauthenticated/build_jobs"
        return try {
            val uid = requireUserId()
            val docId = buildJobDocId(job)
            val docRef = db.collection("users")
                .document(uid)
                .collection("build_jobs")
                .document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        fun sanitizeDocId(raw: String): String {
            val cleaned = raw.lowercase()
                .replace(Regex("[^a-z0-9_\\-]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .ifBlank { "item" }
            val hash = abs(raw.lowercase().hashCode()).toString(36)
            return "${cleaned.take(96)}_$hash".take(128)
        }

        fun buildJobDocId(job: CloudBuildJob): String {
            val base = if (job.runId > 0L) {
                "job_${job.buildRepoOwner}_${job.buildRepoName}_${job.runId}"
            } else {
                "job_${job.buildRepoOwner}_${job.buildRepoName}_${job.id}"
            }
            return sanitizeDocId(base)
        }
    }
}

private fun FirestoreInspectedRepo.toDomain(): RepoInspectionReport {
    val resolvedTime = inspectedAt.takeIf { it > 0L }
        ?: (updatedAt ?: createdAt)?.toDate()?.time
        ?: System.currentTimeMillis()
    return RepoInspectionReport(
        fullName = fullName,
        owner = owner,
        repoName = repoName,
        ownerAvatarUrl = ownerAvatarUrl,
        htmlUrl = htmlUrl,
        description = description,
        defaultBranch = defaultBranch,
        primaryLanguage = primaryLanguage,
        stars = stars.toInt(),
        sizeKb = sizeKb.toInt(),
        verdict = ConvertVerdict.fromCode(verdictCode),
        framework = ProjectFramework.fromCode(frameworkCode),
        frameworkLabelAr = frameworkLabelAr,
        summaryAr = summaryAr,
        reasonsAr = reasonsAr,
        checks = emptyList(),
        releaseApks = emptyList(),
        workflowYaml = "",
        existingWorkflowPath = null,
        inspectedAt = resolvedTime
    )
}

private fun FirestoreBuildJob.toDomain(): CloudBuildJob {
    val createdMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    val updatedMillis = (updatedAt ?: createdAt)?.toDate()?.time ?: createdMillis
    val syntheticId = if (runId > 0L) runId else abs(id.hashCode()).toLong().coerceAtLeast(1L)
    return CloudBuildJob(
        id = syntheticId,
        sourceRepoFullName = sourceRepoFullName,
        buildRepoOwner = buildRepoOwner,
        buildRepoName = buildRepoName,
        branch = branch,
        workflowFileName = workflowFileName,
        runId = runId,
        status = status,
        conclusion = conclusion,
        htmlUrl = htmlUrl,
        artifactId = artifactId,
        artifactName = artifactName,
        artifactSizeBytes = artifactSizeBytes,
        artifactDownloadUrl = artifactDownloadUrl,
        frameworkLabelAr = frameworkLabelAr,
        createdAt = createdMillis,
        updatedAt = updatedMillis
    )
}
