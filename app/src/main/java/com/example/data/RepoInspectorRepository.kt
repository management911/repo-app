package com.example.data

import android.util.Base64
import android.util.Log
import com.example.data.local.BuildJobEntity
import com.example.data.local.InspectedRepoEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.RepoDao
import com.example.data.remote.CreateRepoRequestDto
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.GitHubApiService
import com.example.data.remote.GitHubNetworkClient
import com.example.data.remote.GitHubTreeItemDto
import com.example.data.remote.GitHubUserDto
import com.example.data.remote.PutFileRequestDto
import com.example.data.remote.WorkflowDispatchRequestDto
import com.example.domain.CloudBuildJob
import com.example.domain.ConvertVerdict
import com.example.domain.DiagnosticCheck
import com.example.domain.GeneratedAndroidPort
import com.example.domain.GitHubUrlParser
import com.example.domain.ProjectFramework
import com.example.domain.ReleaseApkAsset
import com.example.domain.RepoAnalyzer
import com.example.domain.RepoInspectionReport
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val REPO_TAG = "RepoInspectorRepository"

sealed class InspectionStep {
    data object FetchingRepo : InspectionStep()
    data object ScanningTree : InspectionStep()
    data object CheckingReleases : InspectionStep()
}

class RepoInspectorRepository(
    private val dao: RepoDao,
    private val preferences: PreferencesRepository,
    private val aiPortService: AiAndroidPortService = AiAndroidPortService(),
    private val firestoreSync: FirestoreSyncRepository? = null,
    private val currentUserId: String = ""
) {
    @Volatile
    private var cachedToken: String? = null

    private val api: GitHubApiService by lazy {
        GitHubNetworkClient.createApiService { cachedToken }
    }

    private val moshi by lazy { GitHubNetworkClient.moshi }
    private val stringListAdapter by lazy {
        moshi.adapter<List<String>>(
            Types.newParameterizedType(List::class.java, String::class.java)
        )
    }
    private val checksAdapter by lazy {
        moshi.adapter<List<DiagnosticCheck>>(
            Types.newParameterizedType(List::class.java, DiagnosticCheck::class.java)
        )
    }
    private val releasesAdapter by lazy {
        moshi.adapter<List<ReleaseApkAsset>>(
            Types.newParameterizedType(List::class.java, ReleaseApkAsset::class.java)
        )
    }

    val inspectedHistory: Flow<List<RepoInspectionReport>> =
        if (firestoreSync != null && currentUserId.isNotBlank()) {
            combine(
                firestoreSync.observeInspectedRepos(currentUserId),
                dao.observeInspectedRepos().map { list -> list.associateBy { it.fullName.lowercase() } }
            ) { cloudItems, localMap ->
                cloudItems.map { cloudReport ->
                    val cached = localMap[cloudReport.fullName.lowercase()]?.toDomain()
                    if (cached != null) {
                        cloudReport.copy(
                            checks = cached.checks,
                            releaseApks = cached.releaseApks,
                            workflowYaml = cached.workflowYaml,
                            existingWorkflowPath = cached.existingWorkflowPath
                        )
                    } else {
                        cloudReport
                    }
                }
            }
        } else {
            dao.observeInspectedRepos().map { list -> list.map { it.toDomain() } }
        }

    val buildJobs: Flow<List<CloudBuildJob>> =
        if (firestoreSync != null && currentUserId.isNotBlank()) {
            firestoreSync.observeBuildJobs(currentUserId)
        } else {
            dao.observeBuildJobs().map { list -> list.map { it.toDomain() } }
        }

    val githubToken: Flow<String> = preferences.githubToken
    val githubUsername: Flow<String> = preferences.githubUsername
    val isDarkTheme: Flow<Boolean> = preferences.isDarkTheme

    suspend fun syncTokenFromStorage() {
        cachedToken = preferences.githubToken.first().ifBlank { null }
    }

    suspend fun verifyAndSaveToken(rawToken: String): Result<GitHubUserDto> {
        val cleanToken = rawToken.trim()
        if (cleanToken.isBlank()) {
            return Result.failure(IllegalArgumentException("يرجى إدخال رمز GitHub أولاً"))
        }
        val previousToken = cachedToken
        cachedToken = cleanToken
        return try {
            val response = api.getAuthenticatedUser()
            if (response.isSuccessful && response.body() != null) {
                val user = response.body()!!
                preferences.saveGitHubCredentials(cleanToken, user.login)
                Result.success(user)
            } else {
                cachedToken = previousToken
                val msg = when (response.code()) {
                    401 -> "الرمز غير صالح أو منتهي الصلاحية"
                    403 -> "الرمز لا يملك الصلاحيات الكافية"
                    else -> "تعذر التحقق من الرمز (رمز الخطأ ${response.code()})"
                }
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: IOException) {
            cachedToken = previousToken
            Result.failure(IOException("تعذر الاتصال بخوادم GitHub للتحقق من الرمز"))
        }
    }

    suspend fun removeToken() {
        cachedToken = null
        preferences.clearGitHubCredentials()
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        preferences.setDarkTheme(enabled)
    }

    suspend fun inspectRepository(
        rawUrl: String,
        onStep: (InspectionStep) -> Unit = {}
    ): Result<RepoInspectionReport> {
        syncTokenFromStorage()
        val parsed = GitHubUrlParser.parse(rawUrl)
            ?: return Result.failure(
                IllegalArgumentException("يرجى إدخال رابط مستودع GitHub صحيح مثل: https://github.com/owner/repo")
            )

        return try {
            onStep(InspectionStep.FetchingRepo)
            val repoResp = api.getRepo(parsed.owner, parsed.repo)
            if (!repoResp.isSuccessful || repoResp.body() == null) {
                return Result.failure(mapHttpError(repoResp.code()))
            }
            val repoDto = repoResp.body()!!

            onStep(InspectionStep.ScanningTree)
            val branch = repoDto.defaultBranch.ifBlank { "main" }
            val treeItems = fetchRepositoryTreeOrRootFallback(parsed.owner, parsed.repo, branch)

            onStep(InspectionStep.CheckingReleases)
            val releasesResp = runCatching { api.getReleases(parsed.owner, parsed.repo) }.getOrNull()
            val releases = if (releasesResp?.isSuccessful == true) {
                releasesResp.body().orEmpty()
            } else {
                emptyList()
            }

            val workflowsResp = runCatching { api.getWorkflows(parsed.owner, parsed.repo) }.getOrNull()
            val workflows = if (workflowsResp?.isSuccessful == true) {
                workflowsResp.body()?.workflows.orEmpty()
            } else {
                emptyList()
            }

            val report = RepoAnalyzer.analyze(
                repo = repoDto,
                treeItems = treeItems,
                releases = releases,
                workflows = workflows
            )

            dao.upsertInspectedRepo(report.toEntity())
            firestoreSync?.upsertInspectedRepo(report)
            Result.success(report)
        } catch (e: IOException) {
            Result.failure(IOException("تعذر الاتصال بخوادم GitHub. تحقق من الإنترنت وحاول مرة أخرى."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateAndroidPortFromRepo(
        report: RepoInspectionReport,
        onProgress: (String) -> Unit
    ): Result<GeneratedAndroidPort> {
        syncTokenFromStorage()
        return try {
            onProgress("جاري فحص شجرة ملفات المشروع (جميع اللغات والأنظمة)…")
            val treeItems = fetchRepositoryTreeOrRootFallback(
                owner = report.owner,
                repo = report.repoName,
                branch = report.defaultBranch
            )
            val blobPaths = treeItems
                .filter { it.type == "blob" || it.type == "file" }
                .map { it.path }

            val samples = mutableListOf<SourceFileSample>()
            val addedPaths = mutableSetOf<String>()
            var totalChars = 0
            val maxTotalChars = 9_000

            // 1. Dedicated README fetch first (works even on truncated/huge repositories)
            onProgress("جاري قراءة ملف README لفهم فكرة المشروع…")
            val readmeResp = runCatching { api.getReadme(report.owner, report.repoName) }.getOrNull()
            val readmeDto = readmeResp?.body()
            if (readmeResp?.isSuccessful == true && readmeDto != null && !readmeDto.content.isNullOrBlank()) {
                val decoded = decodeGitHubBase64(readmeDto.content)
                if (decoded.isNotBlank()) {
                    val snippet = decoded.take(3_000)
                    val path = readmeDto.path.ifBlank { "README.md" }
                    samples += SourceFileSample(path = path, content = snippet)
                    addedPaths += path.lowercase()
                    totalChars += snippet.length
                }
            }

            // 2. Select representative files across ANY text/code language
            val candidatePaths = selectRepresentativeSourcePaths(blobPaths)
                .filter { it.lowercase() !in addedPaths }

            onProgress("جاري قراءة الملفات البرمجية الأساسية (${candidatePaths.size} ملفات)…")
            for (path in candidatePaths) {
                if (totalChars >= maxTotalChars || samples.size >= 6) break
                val text = readRepoFileText(
                    owner = report.owner,
                    repo = report.repoName,
                    branch = report.defaultBranch,
                    path = path
                )
                if (!text.isNullOrBlank()) {
                    val remaining = (maxTotalChars - totalChars).coerceAtMost(2_200)
                    val snippet = text.take(remaining)
                    samples += SourceFileSample(path = path, content = snippet)
                    addedPaths += path.lowercase()
                    totalChars += snippet.length
                }
            }

            onProgress("جاري تحليل الفكرة والخصائص وتوليد تطبيق أندرويد مماثل بـ Jetpack Compose…")
            val generatedPort = aiPortService.generateEquivalentAndroidPort(
                report = report,
                filePathsSample = blobPaths,
                sourceSamples = samples
            )
            Result.success(generatedPort)
        } catch (e: TimeoutCancellationException) {
            Log.e(REPO_TAG, "AI Android port generation timed out", e)
            Result.failure(IllegalStateException("انتهت مهلة التوليد بالذكاء الاصطناعي. يرجى المحاولة مرة أخرى."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(REPO_TAG, "Network error while reading repo for AI port", e)
            Result.failure(IOException("تعذر الاتصال بخوادم GitHub لقراءة ملفات المشروع."))
        } catch (e: Exception) {
            Log.e(
                REPO_TAG,
                "AI Android port generation failed (${e.javaClass.simpleName}: ${e.message} | cause=${e.cause?.javaClass?.simpleName}: ${e.cause?.message})",
                e
            )
            Result.failure(IllegalStateException(formatAiError(e, "تعذر توليد التطبيق المماثل لأندرويد.")))
        }
    }

    suspend fun generateAndroidPortFromDirectCode(
        projectTitle: String,
        fileName: String,
        rawCode: String,
        onProgress: (String) -> Unit
    ): Result<GeneratedAndroidPort> {
        if (rawCode.trim().length < 10) {
            return Result.failure(
                IllegalArgumentException("يرجى لصق كود برمجي أو اختيار ملف كود صالح لتحليله.")
            )
        }
        return try {
            onProgress("جاري قراءة الكود وتحليل فكرته ومهامه لتوليد تطبيق أندرويد مماثل…")
            val port = aiPortService.generateEquivalentAndroidPortFromDirectCode(
                projectTitle = projectTitle,
                fileName = fileName,
                rawCode = rawCode
            )
            Result.success(port)
        } catch (e: TimeoutCancellationException) {
            Log.e(REPO_TAG, "Direct code AI port generation timed out", e)
            Result.failure(IllegalStateException("انتهت مهلة التوليد بالذكاء الاصطناعي. يرجى المحاولة مرة أخرى."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(
                REPO_TAG,
                "Direct code AI port failed (${e.javaClass.simpleName}: ${e.message} | cause=${e.cause?.javaClass?.simpleName}: ${e.cause?.message})",
                e
            )
            Result.failure(IllegalStateException(formatAiError(e, "تعذر تحليل الكود وتوليد تطبيق أندرويد مماثل.")))
        }
    }

    private fun formatAiError(e: Exception, fallbackAr: String): String {
        val outer = e.localizedMessage?.trim().orEmpty()
        val inner = e.cause?.localizedMessage?.trim().orEmpty()
        val combined = buildString {
            if (outer.isNotEmpty()) append(outer)
            if (inner.isNotEmpty() && !outer.contains(inner, ignoreCase = true)) {
                if (isNotEmpty()) append(" — ")
                append(inner)
            }
        }.ifBlank { fallbackAr }

        val lower = combined.lowercase()
        val isPermissionIssue = "permission" in lower || "denied" in lower ||
            "403" in lower || "app check" in lower || "attestation" in lower
        return if (isPermissionIssue) {
            "$combined\n[${com.example.appCheckDiagnosticStatus}]"
        } else {
            combined
        }
    }

    suspend fun publishAndBuildGeneratedPort(
        port: GeneratedAndroidPort,
        onProgress: (String) -> Unit
    ): Result<CloudBuildJob> {
        syncTokenFromStorage()
        if (cachedToken.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("يرجى ربط رمز GitHub PAT من الإعدادات أولاً لرفع المشروع المولّد وبناء ملف APK.")
            )
        }

        return try {
            onProgress("التحقق من حساب GitHub المتصل…")
            val userResp = api.getAuthenticatedUser()
            val myUser = userResp.body()?.login
            if (!userResp.isSuccessful || myUser.isNullOrBlank()) {
                return Result.failure(IllegalStateException("رمز GitHub غير صالح. يرجى تحديثه من الإعدادات."))
            }

            val repoSlug = port.sourceRepoFullName
                .substringAfterLast('/')
                .substringBeforeLast('.')
                .lowercase()
                .replace(Regex("[^a-z0-9-]"), "-")
                .trim('-')
                .ifBlank { "app" }
                .take(28)
            val suffix = (System.currentTimeMillis() / 1000L).toString().takeLast(5)
            val newRepoName = "repo2apk-$repoSlug-$suffix"

            onProgress("إنشاء مستودع أندرويد جديد على حسابك ($newRepoName)…")
            val createResp = api.createUserRepo(
                CreateRepoRequestDto(
                    name = newRepoName,
                    description = "Android Jetpack Compose equivalent of ${port.sourceRepoFullName} generated by Repo2APK",
                    isPrivate = false,
                    autoInit = true
                )
            )
            if (!createResp.isSuccessful || createResp.body() == null) {
                return Result.failure(
                    IllegalStateException("تعذر إنشاء مستودع جديد على حسابك (تأكد من صلاحيتي repo و workflow). رمز الخطأ: ${createResp.code()}")
                )
            }

            val createdRepo = createResp.body()!!
            val targetOwner = createdRepo.owner.login.ifBlank { myUser }
            val targetBranch = createdRepo.defaultBranch.ifBlank { "main" }

            delay(1500)

            for ((index, file) in port.files.withIndex()) {
                onProgress("رفع ملفات تطبيق أندرويد (${index + 1}/${port.files.size}): ${file.path.substringAfterLast('/')}…")
                val encoded = Base64.encodeToString(
                    file.content.toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                val putResp = api.putFileContent(
                    owner = targetOwner,
                    repo = newRepoName,
                    path = GitHubUrlParser.encodeRepoPath(file.path),
                    body = PutFileRequestDto(
                        message = "Add ${file.path} via Repo2APK",
                        contentBase64 = encoded,
                        branch = targetBranch
                    )
                )
                if (!putResp.isSuccessful) {
                    val hint = if (putResp.code() == 403 || putResp.code() == 404) {
                        "تأكد من تفعيل صلاحيتي repo و workflow في الرمز."
                    } else {
                        "رمز الخطأ: ${putResp.code()}"
                    }
                    return Result.failure(IllegalStateException("فشل رفع الملف ${file.path}. $hint"))
                }
            }

            val workflowFileName = "repo2apk-build.yml"
            onProgress("تشغيل خادم GitHub Actions لتجميع وبناء ملف APK…")
            delay(2000)

            val dispatchResp = api.dispatchWorkflow(
                owner = targetOwner,
                repo = newRepoName,
                workflowId = workflowFileName,
                body = WorkflowDispatchRequestDto(ref = targetBranch)
            )
            if (!dispatchResp.isSuccessful) {
                return Result.failure(
                    IllegalStateException("تم رفع الكود ولكن تعذر تشغيل GitHub Actions (رمز الخطأ: ${dispatchResp.code()}).")
                )
            }

            onProgress("تسجيل عملية بناء APK ومتابعتها…")
            var latestRunId = 0L
            var runStatus = "queued"
            var runHtmlUrl = "https://github.com/$targetOwner/$newRepoName/actions"
            repeat(5) {
                delay(2000)
                val runsResp = api.getWorkflowRuns(targetOwner, newRepoName, perPage = 5)
                val matchedRun = runsResp.body()?.workflowRuns?.firstOrNull()
                if (matchedRun != null && matchedRun.id > 0L) {
                    latestRunId = matchedRun.id
                    runStatus = matchedRun.status ?: "queued"
                    runHtmlUrl = matchedRun.htmlUrl.ifBlank { runHtmlUrl }
                    return@repeat
                }
            }

            val entity = BuildJobEntity(
                sourceRepoFullName = "${port.sourceRepoFullName} → APK",
                buildRepoOwner = targetOwner,
                buildRepoName = newRepoName,
                branch = targetBranch,
                workflowFileName = workflowFileName,
                runId = latestRunId,
                status = runStatus,
                conclusion = null,
                htmlUrl = runHtmlUrl,
                artifactId = null,
                artifactName = null,
                artifactSizeBytes = null,
                artifactDownloadUrl = null,
                frameworkLabelAr = "تطبيق أندرويد مولّد بالذكاء الاصطناعي (Compose)"
            )
            val insertedId = dao.insertBuildJob(entity)
            val savedJob = entity.copy(id = insertedId).toDomain()
            firestoreSync?.upsertBuildJob(savedJob)
            Result.success(savedJob)
        } catch (e: IOException) {
            Result.failure(IOException("انقطع الاتصال بخوادم GitHub أثناء رفع وبناء المشروع."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun triggerCloudApkBuild(
        report: RepoInspectionReport,
        onProgress: (String) -> Unit
    ): Result<CloudBuildJob> {
        syncTokenFromStorage()
        if (cachedToken.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("يرجى ربط رمز GitHub PAT من الإعدادات أولاً لتشغيل البناء السحابي.")
            )
        }
        if (report.verdict != ConvertVerdict.CONVERTIBLE || report.workflowYaml.isBlank()) {
            return Result.failure(
                IllegalStateException("هذا المستودع لا يحتوي على بنية Android قابلة للبناء المباشر.")
            )
        }

        return try {
            onProgress("التحقق من حساب GitHub المتصل…")
            val userResp = api.getAuthenticatedUser()
            val myUser = userResp.body()?.login
            if (!userResp.isSuccessful || myUser.isNullOrBlank()) {
                return Result.failure(IllegalStateException("رمز GitHub غير صالح. يرجى تحديثه من الإعدادات."))
            }

            var targetOwner = report.owner
            var targetRepo = report.repoName
            var targetBranch = report.defaultBranch

            if (!report.owner.equals(myUser, ignoreCase = true)) {
                onProgress("جاري عمل Fork للمستودع إلى حسابك ($myUser)…")
                val forkResp = api.forkRepo(report.owner, report.repoName)
                if (forkResp.isSuccessful && forkResp.body() != null) {
                    val forked = forkResp.body()!!
                    targetOwner = forked.owner.login.ifBlank { myUser }
                    targetRepo = forked.name.ifBlank { report.repoName }
                    targetBranch = forked.defaultBranch.ifBlank { report.defaultBranch }
                } else if (forkResp.code() != 202) {
                    return Result.failure(
                        IllegalStateException("تعذر عمل Fork للمستودع (تأكد من صلاحية repo في الرمز). رمز الخطأ: ${forkResp.code()}")
                    )
                }

                onProgress("انتظار تجهيز النسخة على حسابك في GitHub…")
                var forkReady = false
                repeat(6) {
                    delay(2000)
                    val check = api.getRepo(targetOwner, targetRepo)
                    if (check.isSuccessful && check.body() != null) {
                        targetBranch = check.body()!!.defaultBranch.ifBlank { targetBranch }
                        forkReady = true
                        return@repeat
                    }
                }
                if (!forkReady) {
                    return Result.failure(IllegalStateException("استغرق تجهيز Fork وقتاً أطول من المعتاد. حاول مجدداً بعد ثوانٍ."))
                }
            }

            val workflowFileName = "repo2apk-build.yml"
            val workflowPath = ".github/workflows/$workflowFileName"
            val encodedWorkflowPath = GitHubUrlParser.encodeRepoPath(workflowPath)

            onProgress("إضافة ملف سير عمل البناء ($workflowFileName)…")
            val existingFileResp = runCatching {
                api.getFileContent(targetOwner, targetRepo, encodedWorkflowPath)
            }.getOrNull()
            val existingSha = if (existingFileResp?.isSuccessful == true) {
                existingFileResp.body()?.sha
            } else {
                null
            }

            val encodedYaml = Base64.encodeToString(
                report.workflowYaml.toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            val putResp = api.putFileContent(
                owner = targetOwner,
                repo = targetRepo,
                path = encodedWorkflowPath,
                body = PutFileRequestDto(
                    message = "Configure Repo2APK Android build workflow",
                    contentBase64 = encodedYaml,
                    branch = targetBranch,
                    sha = existingSha
                )
            )
            if (!putResp.isSuccessful) {
                val hint = if (putResp.code() == 403 || putResp.code() == 404) {
                    "تأكد أن رمز GitHub يملك صلاحيتي repo و workflow."
                } else {
                    "رمز الخطأ: ${putResp.code()}"
                }
                return Result.failure(IllegalStateException("تعذر إضافة ملف سير عمل البناء. $hint"))
            }

            onProgress("تشغيل خادم GitHub Actions لبناء ملف APK…")
            delay(1800)
            val dispatchResp = api.dispatchWorkflow(
                owner = targetOwner,
                repo = targetRepo,
                workflowId = workflowFileName,
                body = WorkflowDispatchRequestDto(ref = targetBranch)
            )
            if (!dispatchResp.isSuccessful) {
                return Result.failure(
                    IllegalStateException("تعذر تشغيل GitHub Actions (تأكد من تفعيل Actions في النسخة وصلاحية workflow). رمز الخطأ: ${dispatchResp.code()}")
                )
            }

            onProgress("جاري تسجيل عملية البناء ومتابعتها…")
            var latestRunId = 0L
            var runStatus = "queued"
            var runHtmlUrl = "https://github.com/$targetOwner/$targetRepo/actions"
            repeat(5) {
                delay(2000)
                val runsResp = api.getWorkflowRuns(targetOwner, targetRepo, perPage = 5)
                val matchedRun = runsResp.body()?.workflowRuns?.firstOrNull()
                if (matchedRun != null && matchedRun.id > 0L) {
                    latestRunId = matchedRun.id
                    runStatus = matchedRun.status ?: "queued"
                    runHtmlUrl = matchedRun.htmlUrl.ifBlank { runHtmlUrl }
                    return@repeat
                }
            }

            val entity = BuildJobEntity(
                sourceRepoFullName = report.fullName,
                buildRepoOwner = targetOwner,
                buildRepoName = targetRepo,
                branch = targetBranch,
                workflowFileName = workflowFileName,
                runId = latestRunId,
                status = runStatus,
                conclusion = null,
                htmlUrl = runHtmlUrl,
                artifactId = null,
                artifactName = null,
                artifactSizeBytes = null,
                artifactDownloadUrl = null,
                frameworkLabelAr = report.frameworkLabelAr
            )
            val insertedId = dao.insertBuildJob(entity)
            val savedJob = entity.copy(id = insertedId).toDomain()
            firestoreSync?.upsertBuildJob(savedJob)
            Result.success(savedJob)
        } catch (e: IOException) {
            Result.failure(IOException("انقطع الاتصال بخوادم GitHub أثناء إعداد البناء."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshBuildJob(job: CloudBuildJob): Result<CloudBuildJob> {
        syncTokenFromStorage()
        return try {
            var runId = job.runId
            var status = job.status
            var conclusion = job.conclusion
            var htmlUrl = job.htmlUrl

            if (runId == 0L) {
                val runsResp = api.getWorkflowRuns(job.buildRepoOwner, job.buildRepoName, perPage = 5)
                val run = runsResp.body()?.workflowRuns?.firstOrNull()
                if (run != null) {
                    runId = run.id
                    status = run.status ?: status
                    conclusion = run.conclusion
                    htmlUrl = run.htmlUrl.ifBlank { htmlUrl }
                }
            } else {
                val runResp = api.getWorkflowRun(job.buildRepoOwner, job.buildRepoName, runId)
                if (runResp.isSuccessful && runResp.body() != null) {
                    val run = runResp.body()!!
                    status = run.status ?: status
                    conclusion = run.conclusion
                    htmlUrl = run.htmlUrl.ifBlank { htmlUrl }
                }
            }

            var artifactId = job.artifactId
            var artifactName = job.artifactName
            var artifactSize = job.artifactSizeBytes
            var artifactUrl = job.artifactDownloadUrl

            if (runId > 0L && status.equals("completed", ignoreCase = true) &&
                conclusion.equals("success", ignoreCase = true)
            ) {
                val artResp = api.getRunArtifacts(job.buildRepoOwner, job.buildRepoName, runId)
                val artifact = artResp.body()?.artifacts?.firstOrNull { !it.expired }
                if (artifact != null) {
                    artifactId = artifact.id
                    artifactName = artifact.name
                    artifactSize = artifact.sizeInBytes
                    artifactUrl = artifact.archiveDownloadUrl
                }
            }

            val updatedEntity = BuildJobEntity(
                id = job.id,
                sourceRepoFullName = job.sourceRepoFullName,
                buildRepoOwner = job.buildRepoOwner,
                buildRepoName = job.buildRepoName,
                branch = job.branch,
                workflowFileName = job.workflowFileName,
                runId = runId,
                status = status,
                conclusion = conclusion,
                htmlUrl = htmlUrl,
                artifactId = artifactId,
                artifactName = artifactName,
                artifactSizeBytes = artifactSize,
                artifactDownloadUrl = artifactUrl,
                frameworkLabelAr = job.frameworkLabelAr,
                createdAt = job.createdAt,
                updatedAt = System.currentTimeMillis()
            )
            dao.updateBuildJob(updatedEntity)
            val updatedJob = updatedEntity.toDomain()
            firestoreSync?.upsertBuildJob(updatedJob)
            Result.success(updatedJob)
        } catch (e: IOException) {
            Result.failure(IOException("تعذر تحديث حالة البناء. تحقق من الإنترنت."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteHistoryItem(fullName: String): Result<Unit> {
        dao.deleteInspectedRepo(fullName)
        return firestoreSync?.deleteInspectedRepo(fullName) ?: Result.success(Unit)
    }

    suspend fun clearHistory(): Result<Unit> {
        dao.clearAllInspectedRepos()
        return firestoreSync?.clearAllInspectedRepos() ?: Result.success(Unit)
    }

    suspend fun deleteBuildJob(id: Long, job: CloudBuildJob? = null): Result<Unit> {
        dao.deleteBuildJob(id)
        return if (job != null && firestoreSync != null) {
            firestoreSync.deleteBuildJob(job)
        } else {
            Result.success(Unit)
        }
    }

    private suspend fun fetchRepositoryTreeOrRootFallback(
        owner: String,
        repo: String,
        branch: String
    ): List<GitHubTreeItemDto> {
        val encodedBranch = GitHubUrlParser.encodeRepoPath(branch.ifBlank { "main" })
        val treeResp = runCatching {
            api.getRepoTree(owner, repo, encodedBranch, recursive = 1)
        }.getOrNull()

        val treeItems = if (treeResp?.isSuccessful == true) {
            treeResp.body()?.tree.orEmpty()
        } else {
            emptyList()
        }
        if (treeItems.isNotEmpty()) return treeItems

        // Fallback to root directory listing (works on massive or non-recursive trees)
        val rootResp = runCatching { api.getRootContents(owner, repo) }.getOrNull()
        val entries = if (rootResp?.isSuccessful == true) rootResp.body().orEmpty() else emptyList()
        return entries.map { entry ->
            GitHubTreeItemDto(
                path = entry.path.ifBlank { entry.name },
                type = if (entry.type == "dir") "tree" else "blob",
                size = entry.size
            )
        }
    }

    private suspend fun readRepoFileText(
        owner: String,
        repo: String,
        branch: String,
        path: String
    ): String? {
        // Prefer raw.githubusercontent.com for unauthenticated public reads to preserve GitHub REST quota
        if (cachedToken.isNullOrBlank()) {
            val raw = GitHubNetworkClient.fetchPublicRawFile(owner, repo, branch, path)
            if (!raw.isNullOrBlank()) return raw
        }
        val encodedPath = GitHubUrlParser.encodeRepoPath(path)
        val resp = runCatching { api.getFileContent(owner, repo, encodedPath) }.getOrNull()
        val body = resp?.body()
        if (resp?.isSuccessful == true && body != null && !body.content.isNullOrBlank()) {
            return decodeGitHubBase64(body.content)
        }
        // Final fallback to public raw endpoint if authenticated API skipped >1MB file content
        return GitHubNetworkClient.fetchPublicRawFile(owner, repo, branch, path)
    }

    private fun selectRepresentativeSourcePaths(paths: List<String>): List<String> {
        val selected = linkedSetOf<String>()
        val lowerMap = paths.associateBy { it.lowercase() }

        val readme = paths.firstOrNull {
            val l = it.lowercase()
            l == "readme.md" || l == "readme.rst" || l == "readme.txt" || l == "readme"
        }
        if (readme != null) selected += readme

        val manifests = listOf(
            "package.json", "requirements.txt", "pyproject.toml", "setup.py",
            "cargo.toml", "go.mod", "pubspec.yaml", "composer.json", "gemfile",
            "pom.xml", "cmakelists.txt", "makefile", "index.html", "dockerfile"
        )
        for (m in manifests) {
            lowerMap[m]?.let { selected += it }
        }

        val binaryOrIgnoredExtensions = setOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".ico", ".svg",
            ".pdf", ".zip", ".tar", ".gz", ".7z", ".rar", ".apk", ".aab", ".ipa",
            ".jar", ".war", ".class", ".dex", ".so", ".dll", ".exe", ".bin", ".wasm",
            ".mp3", ".wav", ".ogg", ".mp4", ".mov", ".avi", ".mkv",
            ".ttf", ".otf", ".woff", ".woff2", ".eot", ".lock", ".map", ".min.js", ".min.css", ".d.ts"
        )
        val ignoredDirs = listOf(
            "node_modules/", "dist/", "build/", "vendor/", "target/", ".git/",
            "__pycache__/", ".venv/", "venv/", "pods/", ".gradle/"
        )
        val priorityNames = listOf(
            "app", "main", "index", "contentview", "home", "page",
            "cli", "server", "engine", "core", "bot", "game", "window", "view"
        )

        val readableFiles = paths.filter { path ->
            val l = path.lowercase()
            val fileName = l.substringAfterLast('/')
            ignoredDirs.none { l.contains(it) } &&
                !l.contains("/test/") && !l.contains("/tests/") && !l.startsWith("test/") &&
                !fileName.startsWith(".") &&
                fileName != "license" && fileName != "license.md" && fileName != "package-lock.json" &&
                fileName != "yarn.lock" && fileName != "pnpm-lock.yaml" &&
                binaryOrIgnoredExtensions.none { l.endsWith(it) }
        }

        val rankedFiles = readableFiles.sortedWith(
            compareBy<String>(
                { path ->
                    val name = path.substringAfterLast('/').substringBeforeLast('.').lowercase()
                    if (priorityNames.any { name == it || name.startsWith(it) }) 0 else 1
                },
                { it.count { ch -> ch == '/' } },
                { it.length }
            )
        )

        for (file in rankedFiles) {
            if (selected.size >= 6) break
            selected += file
        }
        return selected.toList()
    }

    private fun decodeGitHubBase64(encoded: String): String {
        val cleaned = encoded.replace("\n", "").replace("\r", "")
        return runCatching {
            String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun mapHttpError(code: Int): Exception {
        return when (code) {
            404 -> IllegalStateException("المستودع غير موجود أو خاص (يمكنك ربط رمز GitHub للوصول للمستودعات الخاصة).")
            403, 429 -> IllegalStateException("تم تجاوز حد طلبات GitHub العام. أضف رمز GitHub في الإعدادات للمتابعة بدون قيود.")
            401 -> IllegalStateException("رمز GitHub المحفوظ غير صالح. يرجى التحقق منه في الإعدادات.")
            else -> IllegalStateException("رد خادم GitHub برمز الخطأ $code.")
        }
    }

    private fun RepoInspectionReport.toEntity(): InspectedRepoEntity {
        return InspectedRepoEntity(
            fullName = fullName,
            owner = owner,
            repoName = repoName,
            ownerAvatarUrl = ownerAvatarUrl,
            htmlUrl = htmlUrl,
            description = description,
            defaultBranch = defaultBranch,
            primaryLanguage = primaryLanguage,
            stars = stars,
            sizeKb = sizeKb,
            verdictCode = verdict.code,
            frameworkCode = framework.code,
            frameworkLabelAr = frameworkLabelAr,
            summaryAr = summaryAr,
            reasonsSerialized = stringListAdapter.toJson(reasonsAr),
            checksSerialized = checksAdapter.toJson(checks),
            releaseApksSerialized = releasesAdapter.toJson(releaseApks),
            workflowYaml = workflowYaml,
            existingWorkflowPath = existingWorkflowPath,
            inspectedAt = inspectedAt
        )
    }

    private fun InspectedRepoEntity.toDomain(): RepoInspectionReport {
        val reasons = runCatching { stringListAdapter.fromJson(reasonsSerialized) }.getOrNull().orEmpty()
        val checks = runCatching { checksAdapter.fromJson(checksSerialized) }.getOrNull().orEmpty()
        val apks = runCatching { releasesAdapter.fromJson(releaseApksSerialized) }.getOrNull().orEmpty()

        return RepoInspectionReport(
            fullName = fullName,
            owner = owner,
            repoName = repoName,
            ownerAvatarUrl = ownerAvatarUrl,
            htmlUrl = htmlUrl,
            description = description,
            defaultBranch = defaultBranch,
            primaryLanguage = primaryLanguage,
            stars = stars,
            sizeKb = sizeKb,
            verdict = ConvertVerdict.fromCode(verdictCode),
            framework = ProjectFramework.fromCode(frameworkCode),
            frameworkLabelAr = frameworkLabelAr,
            summaryAr = summaryAr,
            reasonsAr = reasons,
            checks = checks,
            releaseApks = apks,
            workflowYaml = workflowYaml,
            existingWorkflowPath = existingWorkflowPath,
            inspectedAt = inspectedAt
        )
    }

    private fun BuildJobEntity.toDomain(): CloudBuildJob {
        return CloudBuildJob(
            id = id,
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
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}
