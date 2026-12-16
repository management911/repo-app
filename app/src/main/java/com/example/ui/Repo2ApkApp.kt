package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.ApkDownloadHelper
import com.example.domain.GitHubUrlParser
import com.example.ui.screens.BuildsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.Repo2ApkTheme
import kotlinx.coroutines.launch

object NavRoutes {
    const val ROUTE_INSPECTOR = "inspector"
    const val ROUTE_BUILDS = "builds"
    const val ROUTE_HISTORY = "history"
    const val ROUTE_SETTINGS = "settings"
}

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelDestinations = listOf(
    NavDestination(
        route = NavRoutes.ROUTE_INSPECTOR,
        labelRes = R.string.nav_inspector,
        selectedIcon = Icons.Filled.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_tab_inspector"
    ),
    NavDestination(
        route = NavRoutes.ROUTE_BUILDS,
        labelRes = R.string.nav_builds,
        selectedIcon = Icons.Filled.BuildCircle,
        unselectedIcon = Icons.Outlined.BuildCircle,
        testTag = "nav_tab_builds"
    ),
    NavDestination(
        route = NavRoutes.ROUTE_HISTORY,
        labelRes = R.string.nav_history,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_tab_history"
    ),
    NavDestination(
        route = NavRoutes.ROUTE_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings"
    )
)

@Composable
fun Repo2ApkApp(
    viewModel: MainViewModel,
    userDisplayName: String = "",
    userEmail: String = "",
    onSignOut: () -> Unit = {}
) {
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val inspectState by viewModel.inspectState.collectAsStateWithLifecycle()
    val cloudBuildState by viewModel.cloudBuildState.collectAsStateWithLifecycle()
    val aiPortState by viewModel.aiPortState.collectAsStateWithLifecycle()
    val directCodeTitle by viewModel.directCodeTitle.collectAsStateWithLifecycle()
    val directCodeFileName by viewModel.directCodeFileName.collectAsStateWithLifecycle()
    val directCodeContent by viewModel.directCodeContent.collectAsStateWithLifecycle()
    val directPortState by viewModel.directPortState.collectAsStateWithLifecycle()
    val tokenState by viewModel.tokenState.collectAsStateWithLifecycle()
    val githubToken by viewModel.githubToken.collectAsStateWithLifecycle()
    val githubUsername by viewModel.githubUsername.collectAsStateWithLifecycle()
    val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val buildJobs by viewModel.buildJobs.collectAsStateWithLifecycle()
    val refreshingJobId by viewModel.refreshingJobId.collectAsStateWithLifecycle()
    val cloudSyncError by viewModel.cloudSyncError.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: NavRoutes.ROUTE_INSPECTOR
    val activeBuildsCount = buildJobs.count { !it.isFinished }

    LaunchedEffect(cloudSyncError) {
        val err = cloudSyncError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearCloudSyncError()
        }
    }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openSafeGitHubUrl(url: String) {
        if (!GitHubUrlParser.isSafeGitHubWebUrl(url)) {
            showMessage("رابط غير صالح للفتح")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }.onFailure {
            showMessage("تعذر فتح المتصفح على هذا الجهاز")
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Repo2ApkTheme(darkTheme = isDarkTheme) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 840.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                TopLevelDestinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(dest.route) },
                                        modifier = Modifier.testTag(dest.testTag),
                                        icon = {
                                            NavDestinationIcon(
                                                dest = dest,
                                                selected = selected,
                                                badgeCount = if (dest.route == NavRoutes.ROUTE_BUILDS) activeBuildsCount else 0
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                TopLevelDestinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToTab(dest.route) },
                                        modifier = Modifier.testTag(dest.testTag),
                                        icon = {
                                            NavDestinationIcon(
                                                dest = dest,
                                                selected = selected,
                                                badgeCount = if (dest.route == NavRoutes.ROUTE_BUILDS) activeBuildsCount else 0
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) }
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = NavRoutes.ROUTE_INSPECTOR,
                            modifier = Modifier.weight(1f)
                        ) {
                            composable(NavRoutes.ROUTE_INSPECTOR) {
                                InspectorScreen(
                                    urlInput = urlInput,
                                    inspectState = inspectState,
                                    cloudBuildState = cloudBuildState,
                                    aiPortState = aiPortState,
                                    directCodeTitle = directCodeTitle,
                                    directCodeFileName = directCodeFileName,
                                    directCodeContent = directCodeContent,
                                    directPortState = directPortState,
                                    hasGitHubToken = githubToken.isNotBlank(),
                                    sampleSuggestions = viewModel.sampleSuggestions,
                                    onUrlChange = viewModel::updateUrlInput,
                                    onClearUrl = viewModel::clearUrlInput,
                                    onInspect = viewModel::inspectUrl,
                                    onDirectCodeTitleChange = viewModel::updateDirectCodeTitle,
                                    onDirectCodeContentChange = viewModel::updateDirectCodeContent,
                                    onLoadDirectCodeFile = viewModel::loadDirectCodeFile,
                                    onClearDirectCode = viewModel::clearDirectCode,
                                    onGenerateDirectCodePort = viewModel::generateAndroidPortFromDirectCode,
                                    onShowMessage = ::showMessage,
                                    onOpenGitHubUrl = ::openSafeGitHubUrl,
                                    onDownloadReleaseApk = { asset ->
                                        val res = ApkDownloadHelper.enqueueDownload(
                                            context = context,
                                            url = asset.downloadUrl,
                                            suggestedFileName = asset.assetName,
                                            title = "تحميل ${asset.assetName}"
                                        )
                                        res.fold(
                                            onSuccess = { showMessage(context.getString(R.string.download_started_toast)) },
                                            onFailure = { showMessage(it.message ?: "تعذر بدء التحميل") }
                                        )
                                    },
                                    onStartCloudBuild = { report ->
                                        viewModel.startCloudBuild(report) {
                                            showMessage("تم تشغيل البناء السحابي على GitHub Actions!")
                                            navigateToTab(NavRoutes.ROUTE_BUILDS)
                                        }
                                    },
                                    onGenerateAndroidPort = viewModel::generateAndroidPort,
                                    onBuildGeneratedPortApk = { port ->
                                        viewModel.buildGeneratedPortToApk(port) {
                                            showMessage("تم رفع التطبيق المولّد وتشغيل بناء APK على GitHub Actions!")
                                            navigateToTab(NavRoutes.ROUTE_BUILDS)
                                        }
                                    },
                                    onGoToSettings = { navigateToTab(NavRoutes.ROUTE_SETTINGS) },
                                    onCopyYaml = { yaml ->
                                        clipboard.setText(AnnotatedString(yaml))
                                        showMessage(context.getString(R.string.yaml_copied_toast))
                                    },
                                    onShareYaml = { yaml ->
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "repo2apk-build.yml")
                                            putExtra(Intent.EXTRA_TEXT, yaml)
                                        }
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(shareIntent, "مشاركة ملف GitHub Actions")
                                            )
                                        }
                                    },
                                    onCopyFile = { content ->
                                        clipboard.setText(AnnotatedString(content))
                                        showMessage(context.getString(R.string.file_copied_toast))
                                    },
                                    onSharePort = { port ->
                                        val bundleText = buildString {
                                            appendLine("Repo2APK Android Port for ${port.sourceRepoFullName}")
                                            appendLine("App Name: ${port.appName}")
                                            appendLine("Package: ${port.packageName}")
                                            appendLine()
                                            port.files.forEach { file ->
                                                appendLine("=== ${file.path} ===")
                                                appendLine(file.content)
                                                appendLine()
                                            }
                                        }
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "${port.appName} - Android Project")
                                            putExtra(Intent.EXTRA_TEXT, bundleText)
                                        }
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(shareIntent, "مشاركة مشروع أندرويد المولّد")
                                            )
                                        }
                                    }
                                )
                            }

                            composable(NavRoutes.ROUTE_BUILDS) {
                                BuildsScreen(
                                    jobs = buildJobs,
                                    refreshingJobId = refreshingJobId,
                                    onRefreshJob = { job ->
                                        viewModel.refreshBuildJob(job) { msg -> showMessage(msg) }
                                    },
                                    onDownloadArtifact = { job ->
                                        val url = job.artifactDownloadUrl
                                        if (url.isNullOrBlank()) {
                                            showMessage("حزمة APK غير جاهزة بعد. اضغط تحديث الحالة.")
                                        } else {
                                            val fileName = "${job.buildRepoName}_${job.artifactName ?: "apk"}.zip"
                                            val res = ApkDownloadHelper.enqueueDownload(
                                                context = context,
                                                url = url,
                                                suggestedFileName = fileName,
                                                title = "تحميل حزمة ${job.buildRepoName}",
                                                bearerToken = githubToken.ifBlank { null }
                                            )
                                            res.fold(
                                                onSuccess = { showMessage(context.getString(R.string.download_started_toast)) },
                                                onFailure = { showMessage(it.message ?: "تعذر بدء التحميل") }
                                            )
                                        }
                                    },
                                    onOpenRunUrl = ::openSafeGitHubUrl,
                                    onDeleteJob = viewModel::deleteBuildJob
                                )
                            }

                            composable(NavRoutes.ROUTE_HISTORY) {
                                HistoryScreen(
                                    items = filteredHistory,
                                    selectedFilter = historyFilter,
                                    onSelectFilter = viewModel::setHistoryFilter,
                                    onSelectReport = { report ->
                                        viewModel.selectCachedReport(report)
                                        navigateToTab(NavRoutes.ROUTE_INSPECTOR)
                                    },
                                    onDeleteItem = viewModel::deleteHistoryItem
                                )
                            }

                            composable(NavRoutes.ROUTE_SETTINGS) {
                                SettingsScreen(
                                    userDisplayName = userDisplayName,
                                    userEmail = userEmail,
                                    onSignOut = onSignOut,
                                    connectedUsername = githubUsername,
                                    hasToken = githubToken.isNotBlank(),
                                    tokenState = tokenState,
                                    isDarkTheme = isDarkTheme,
                                    onVerifyAndSaveToken = viewModel::verifyAndSaveToken,
                                    onRemoveToken = {
                                        viewModel.removeToken()
                                        showMessage("تمت إزالة رمز GitHub")
                                    },
                                    onOpenCreateTokenPage = {
                                        openSafeGitHubUrl("https://github.com/settings/tokens/new?scopes=repo,workflow&description=Repo2APK")
                                    },
                                    onToggleDarkTheme = viewModel::setDarkTheme,
                                    onClearHistory = {
                                        viewModel.clearHistory {
                                            showMessage(context.getString(R.string.history_cleared_toast))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavDestinationIcon(
    dest: NavDestination,
    selected: Boolean,
    badgeCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    val label = stringResource(dest.labelRes)
    if (badgeCount > 0) {
        BadgedBox(badge = { Badge { Text(badgeCount.toString()) } }) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
