package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.InspectionStep
import com.example.data.RepoInspectorRepository
import com.example.domain.CloudBuildJob
import com.example.domain.ConvertVerdict
import com.example.domain.GeneratedAndroidPort
import com.example.domain.RepoInspectionReport
import com.example.domain.SampleRepoSuggestion
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface InspectUiState {
    data object Idle : InspectUiState
    data class Scanning(val step: InspectionStep) : InspectUiState
    data class Success(val report: RepoInspectionReport) : InspectUiState
    data class Error(val message: String) : InspectUiState
}

sealed interface CloudBuildUiState {
    data object Idle : CloudBuildUiState
    data class Running(val stepMessage: String) : CloudBuildUiState
    data class Triggered(val job: CloudBuildJob) : CloudBuildUiState
    data class Error(val message: String) : CloudBuildUiState
}

sealed interface AiPortUiState {
    data object Idle : AiPortUiState
    data class Generating(val stepMessage: String) : AiPortUiState
    data class Success(val port: GeneratedAndroidPort) : AiPortUiState
    data class Error(val message: String) : AiPortUiState
}

sealed interface TokenUiState {
    data object Idle : TokenUiState
    data object Verifying : TokenUiState
    data class Success(val username: String) : TokenUiState
    data class Error(val message: String) : TokenUiState
}

class MainViewModel(
    private val repository: RepoInspectorRepository
) : ViewModel() {

    val sampleSuggestions: List<SampleRepoSuggestion> = listOf(
        SampleRepoSuggestion("Termux App", "termux/termux-app", "Android + APK"),
        SampleRepoSuggestion("Now in Android", "android/nowinandroid", "Kotlin Gradle"),
        SampleRepoSuggestion("Excalidraw", "excalidraw/excalidraw", "ويب → أندرويد"),
        SampleRepoSuggestion("Flask Python", "pallets/flask", "Python → أندرويد")
    )

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _inspectState = MutableStateFlow<InspectUiState>(InspectUiState.Idle)
    val inspectState: StateFlow<InspectUiState> = _inspectState.asStateFlow()

    private val _cloudBuildState = MutableStateFlow<CloudBuildUiState>(CloudBuildUiState.Idle)
    val cloudBuildState: StateFlow<CloudBuildUiState> = _cloudBuildState.asStateFlow()

    private val _aiPortState = MutableStateFlow<AiPortUiState>(AiPortUiState.Idle)
    val aiPortState: StateFlow<AiPortUiState> = _aiPortState.asStateFlow()

    private val _directCodeTitle = MutableStateFlow("")
    val directCodeTitle: StateFlow<String> = _directCodeTitle.asStateFlow()

    private val _directCodeFileName = MutableStateFlow("")
    val directCodeFileName: StateFlow<String> = _directCodeFileName.asStateFlow()

    private val _directCodeContent = MutableStateFlow("")
    val directCodeContent: StateFlow<String> = _directCodeContent.asStateFlow()

    private val _directPortState = MutableStateFlow<AiPortUiState>(AiPortUiState.Idle)
    val directPortState: StateFlow<AiPortUiState> = _directPortState.asStateFlow()

    private val _tokenState = MutableStateFlow<TokenUiState>(TokenUiState.Idle)
    val tokenState: StateFlow<TokenUiState> = _tokenState.asStateFlow()

    private val _refreshingJobId = MutableStateFlow<Long?>(null)
    val refreshingJobId: StateFlow<Long?> = _refreshingJobId.asStateFlow()

    private val _historyFilter = MutableStateFlow<ConvertVerdict?>(null)
    val historyFilter: StateFlow<ConvertVerdict?> = _historyFilter.asStateFlow()

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    val cloudSyncError: StateFlow<String?> = _cloudSyncError.asStateFlow()

    val isDarkTheme: StateFlow<Boolean> = repository.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val githubToken: StateFlow<String> = repository.githubToken
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val githubUsername: StateFlow<String> = repository.githubUsername
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val allHistory: StateFlow<List<RepoInspectionReport>> = repository.inspectedHistory
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            _cloudSyncError.value = firestoreError?.localizedMessage
                ?: error.localizedMessage
                ?: "تعذر مزامنة سجل الفحوصات من السحابة."
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredHistory: StateFlow<List<RepoInspectionReport>> = combine(
        allHistory,
        _historyFilter
    ) { items, filter ->
        if (filter == null) items else items.filter { it.verdict == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buildJobs: StateFlow<List<CloudBuildJob>> = repository.buildJobs
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            _cloudSyncError.value = firestoreError?.localizedMessage
                ?: error.localizedMessage
                ?: "تعذر مزامنة عمليات البناء من السحابة."
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun clearCloudSyncError() {
        _cloudSyncError.value = null
    }

    init {
        viewModelScope.launch {
            repository.syncTokenFromStorage()
        }
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
    }

    fun clearUrlInput() {
        _urlInput.value = ""
        _inspectState.value = InspectUiState.Idle
        _cloudBuildState.value = CloudBuildUiState.Idle
        _aiPortState.value = AiPortUiState.Idle
    }

    fun updateDirectCodeTitle(value: String) {
        _directCodeTitle.value = value
    }

    fun updateDirectCodeContent(value: String) {
        _directCodeContent.value = value
    }

    fun loadDirectCodeFile(fileName: String, content: String) {
        _directCodeFileName.value = fileName
        _directCodeContent.value = content
        if (_directCodeTitle.value.isBlank()) {
            _directCodeTitle.value = fileName.substringBeforeLast('.')
        }
        _directPortState.value = AiPortUiState.Idle
    }

    fun clearDirectCode() {
        _directCodeTitle.value = ""
        _directCodeFileName.value = ""
        _directCodeContent.value = ""
        _directPortState.value = AiPortUiState.Idle
        _cloudBuildState.value = CloudBuildUiState.Idle
    }

    fun generateAndroidPortFromDirectCode() {
        val code = _directCodeContent.value.trim()
        if (code.length < 10) {
            _directPortState.value = AiPortUiState.Error(
                "يرجى لصق كود برمجي أو اختيار ملف كود من جهازك أولاً."
            )
            return
        }
        _cloudBuildState.value = CloudBuildUiState.Idle
        viewModelScope.launch {
            _directPortState.value = AiPortUiState.Generating("جاري قراءة الكود وفهم فكرته ومهامه…")
            val result = repository.generateAndroidPortFromDirectCode(
                projectTitle = _directCodeTitle.value,
                fileName = _directCodeFileName.value,
                rawCode = code
            ) { progress ->
                _directPortState.value = AiPortUiState.Generating(progress)
            }
            result.fold(
                onSuccess = { port ->
                    _directPortState.value = AiPortUiState.Success(port)
                },
                onFailure = { error ->
                    _directPortState.value = AiPortUiState.Error(
                        error.message ?: "تعذر قراءة الكود وتوليد تطبيق أندرويد مماثل."
                    )
                }
            )
        }
    }

    fun inspectUrl(overrideUrl: String? = null) {
        val target = (overrideUrl ?: _urlInput.value).trim()
        if (overrideUrl != null) {
            _urlInput.value = target
        }
        if (target.isBlank()) {
            _inspectState.value = InspectUiState.Error(
                "يرجى لصق رابط مستودع GitHub أولاً مثل: https://github.com/owner/repo"
            )
            return
        }

        _cloudBuildState.value = CloudBuildUiState.Idle
        _aiPortState.value = AiPortUiState.Idle
        viewModelScope.launch {
            _inspectState.value = InspectUiState.Scanning(InspectionStep.FetchingRepo)
            val result = repository.inspectRepository(target) { step ->
                _inspectState.value = InspectUiState.Scanning(step)
            }
            result.fold(
                onSuccess = { report ->
                    _inspectState.value = InspectUiState.Success(report)
                },
                onFailure = { error ->
                    _inspectState.value = InspectUiState.Error(
                        error.message ?: "تعذر فحص المستودع. يرجى المحاولة مجدداً."
                    )
                }
            )
        }
    }

    fun selectCachedReport(report: RepoInspectionReport) {
        _urlInput.value = report.htmlUrl.ifBlank { "https://github.com/${report.fullName}" }
        _inspectState.value = InspectUiState.Success(report)
        _cloudBuildState.value = CloudBuildUiState.Idle
        _aiPortState.value = AiPortUiState.Idle
    }

    fun generateAndroidPort(report: RepoInspectionReport) {
        viewModelScope.launch {
            _aiPortState.value = AiPortUiState.Generating("جاري قراءة فكرة المشروع وأكواده من GitHub…")
            val result = repository.generateAndroidPortFromRepo(report) { progress ->
                _aiPortState.value = AiPortUiState.Generating(progress)
            }
            result.fold(
                onSuccess = { port ->
                    _aiPortState.value = AiPortUiState.Success(port)
                },
                onFailure = { error ->
                    _aiPortState.value = AiPortUiState.Error(
                        error.message ?: "تعذر قراءة المشروع وتوليد تطبيق أندرويد مماثل."
                    )
                }
            )
        }
    }

    fun buildGeneratedPortToApk(port: GeneratedAndroidPort, onSuccessNavigate: () -> Unit = {}) {
        viewModelScope.launch {
            _cloudBuildState.value = CloudBuildUiState.Running("جاري تجهيز رفع التطبيق المولّد وبناء APK…")
            val result = repository.publishAndBuildGeneratedPort(port) { progress ->
                _cloudBuildState.value = CloudBuildUiState.Running(progress)
            }
            result.fold(
                onSuccess = { job ->
                    _cloudBuildState.value = CloudBuildUiState.Triggered(job)
                    onSuccessNavigate()
                },
                onFailure = { error ->
                    _cloudBuildState.value = CloudBuildUiState.Error(
                        error.message ?: "تعذر رفع المشروع وبناء ملف APK."
                    )
                }
            )
        }
    }

    fun startCloudBuild(report: RepoInspectionReport, onSuccessNavigate: () -> Unit = {}) {
        viewModelScope.launch {
            _cloudBuildState.value = CloudBuildUiState.Running("جاري تجهيز خط البناء السحابي…")
            val result = repository.triggerCloudApkBuild(report) { progress ->
                _cloudBuildState.value = CloudBuildUiState.Running(progress)
            }
            result.fold(
                onSuccess = { job ->
                    _cloudBuildState.value = CloudBuildUiState.Triggered(job)
                    onSuccessNavigate()
                },
                onFailure = { error ->
                    _cloudBuildState.value = CloudBuildUiState.Error(
                        error.message ?: "تعذر بدء البناء السحابي."
                    )
                }
            )
        }
    }

    fun refreshBuildJob(job: CloudBuildJob, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            _refreshingJobId.value = job.id
            val result = repository.refreshBuildJob(job)
            _refreshingJobId.value = null
            result.fold(
                onSuccess = { updated ->
                    val statusLabel = when {
                        updated.isSuccess && updated.artifactDownloadUrl != null ->
                            "اكتمل البناء بنجاح وحزمة APK جاهزة للتحميل!"
                        updated.isSuccess -> "اكتمل البناء بنجاح."
                        updated.isFailed -> "فشل البناء على GitHub Actions."
                        else -> "البناء لا يزال قيد التنفيذ (${updated.status})."
                    }
                    onMessage(statusLabel)
                },
                onFailure = { error ->
                    onMessage(error.message ?: "تعذر تحديث حالة البناء.")
                }
            )
        }
    }

    fun deleteBuildJob(id: Long) {
        val targetJob = buildJobs.value.firstOrNull { it.id == id }
        viewModelScope.launch {
            repository.deleteBuildJob(id, targetJob).onFailure { error ->
                _cloudSyncError.value = error.localizedMessage ?: "تعذر حذف عملية البناء من السحابة."
            }
        }
    }

    fun setHistoryFilter(filter: ConvertVerdict?) {
        _historyFilter.value = filter
    }

    fun deleteHistoryItem(fullName: String) {
        viewModelScope.launch {
            repository.deleteHistoryItem(fullName).onFailure { error ->
                _cloudSyncError.value = error.localizedMessage ?: "تعذر حذف العنصر من السحابة."
            }
        }
    }

    fun clearHistory(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.clearHistory().onFailure { error ->
                _cloudSyncError.value = error.localizedMessage ?: "تعذر مسح السجل السحابي."
            }
            onDone()
        }
    }

    fun verifyAndSaveToken(token: String) {
        viewModelScope.launch {
            _tokenState.value = TokenUiState.Verifying
            val result = repository.verifyAndSaveToken(token)
            result.fold(
                onSuccess = { user ->
                    _tokenState.value = TokenUiState.Success(user.login)
                },
                onFailure = { error ->
                    _tokenState.value = TokenUiState.Error(
                        error.message ?: "تعذر التحقق من الرمز."
                    )
                }
            )
        }
    }

    fun removeToken() {
        viewModelScope.launch {
            repository.removeToken()
            _tokenState.value = TokenUiState.Idle
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDarkTheme(enabled)
        }
    }

    class Factory(private val repository: RepoInspectorRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
