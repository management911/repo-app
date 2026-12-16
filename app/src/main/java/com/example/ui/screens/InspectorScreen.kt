package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.InspectionStep
import com.example.domain.GeneratedAndroidPort
import com.example.domain.ReleaseApkAsset
import com.example.domain.RepoInspectionReport
import com.example.domain.SampleRepoSuggestion
import com.example.ui.AiPortUiState
import com.example.ui.CloudBuildUiState
import com.example.ui.InspectUiState
import com.example.ui.components.AiAndroidPortCard
import com.example.ui.components.InspectionReportView
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InspectorScreen(
    urlInput: String,
    inspectState: InspectUiState,
    cloudBuildState: CloudBuildUiState,
    aiPortState: AiPortUiState,
    directCodeTitle: String,
    directCodeFileName: String,
    directCodeContent: String,
    directPortState: AiPortUiState,
    hasGitHubToken: Boolean,
    sampleSuggestions: List<SampleRepoSuggestion>,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onInspect: (String?) -> Unit,
    onDirectCodeTitleChange: (String) -> Unit,
    onDirectCodeContentChange: (String) -> Unit,
    onLoadDirectCodeFile: (String, String) -> Unit,
    onClearDirectCode: () -> Unit,
    onGenerateDirectCodePort: () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenGitHubUrl: (String) -> Unit,
    onDownloadReleaseApk: (ReleaseApkAsset) -> Unit,
    onStartCloudBuild: (RepoInspectionReport) -> Unit,
    onGenerateAndroidPort: (RepoInspectionReport) -> Unit,
    onBuildGeneratedPortApk: (GeneratedAndroidPort) -> Unit,
    onGoToSettings: () -> Unit,
    onCopyYaml: (String) -> Unit,
    onShareYaml: (String) -> Unit,
    onCopyFile: (String) -> Unit,
    onSharePort: (GeneratedAndroidPort) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    var selectedMode by rememberSaveable { mutableIntStateOf(0) } // 0 = GitHub Repo, 1 = Direct Code/File

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val loaded = readTextFileFromUri(context, uri)
            if (loaded != null) {
                onLoadDirectCodeFile(loaded.first, loaded.second)
                onShowMessage(context.getString(R.string.direct_code_file_loaded_toast))
            } else {
                onShowMessage(context.getString(R.string.direct_code_file_error_toast))
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "hero_header") {
                HeroBannerCard()
            }

            item(key = "mode_selector") {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_mode_selector")
                ) {
                    SegmentedButton(
                        selected = selectedMode == 0,
                        onClick = { selectedMode = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("mode_github_repo_button"),
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Link,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    ) {
                        Text(stringResource(R.string.mode_github_repo))
                    }
                    SegmentedButton(
                        selected = selectedMode == 1,
                        onClick = { selectedMode = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("mode_direct_code_button"),
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    ) {
                        Text(stringResource(R.string.mode_direct_code))
                    }
                }
            }

            if (selectedMode == 0) {
                item(key = "url_input_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = urlInput,
                                    onValueChange = onUrlChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("repo_url_input"),
                                    label = {
                                        Text(
                                            text = stringResource(R.string.repo_url_label),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.repo_url_placeholder),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            )
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Link,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    trailingIcon = {
                                        Row {
                                            if (urlInput.isNotEmpty()) {
                                                IconButton(
                                                    onClick = onClearUrl,
                                                    modifier = Modifier.testTag("clear_url_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Clear,
                                                        contentDescription = stringResource(R.string.action_clear)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    clipboard.getText()?.text?.let { pasted ->
                                                        onUrlChange(pasted.trim())
                                                    }
                                                },
                                                modifier = Modifier.testTag("paste_url_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContentPaste,
                                                    contentDescription = stringResource(R.string.action_paste),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Search
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            focusManager.clearFocus()
                                            onInspect(null)
                                        }
                                    )
                                )
                            }

                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    onInspect(null)
                                },
                                enabled = inspectState !is InspectUiState.Scanning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("inspect_repo_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.action_inspect),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                if (inspectState is InspectUiState.Idle) {
                    item(key = "sample_suggestions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.quick_examples_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sampleSuggestions.forEachIndexed { idx, sample ->
                                    AssistChip(
                                        onClick = {
                                            focusManager.clearFocus()
                                            onInspect("https://github.com/${sample.repoSlug}")
                                        },
                                        modifier = Modifier.testTag("sample_repo_chip_$idx"),
                                        label = {
                                            Text(
                                                text = "${sample.labelAr} • ${sample.tagAr}",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            labelColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "inspect_result_state") {
                    AnimatedContent(
                        targetState = inspectState,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "inspect_state_transition"
                    ) { state ->
                        when (state) {
                            InspectUiState.Idle -> Spacer(modifier = Modifier.height(4.dp))

                            is InspectUiState.Scanning -> ScanningProgressCard(step = state.step)

                            is InspectUiState.Error -> ErrorMessageCard(message = state.message)

                            is InspectUiState.Success -> {
                                InspectionReportView(
                                    report = state.report,
                                    hasGitHubToken = hasGitHubToken,
                                    cloudBuildState = cloudBuildState,
                                    aiPortState = aiPortState,
                                    onReInspect = { onInspect(state.report.htmlUrl) },
                                    onOpenGitHubUrl = onOpenGitHubUrl,
                                    onDownloadReleaseApk = onDownloadReleaseApk,
                                    onStartCloudBuild = { onStartCloudBuild(state.report) },
                                    onGenerateAndroidPort = { onGenerateAndroidPort(state.report) },
                                    onBuildGeneratedPortApk = onBuildGeneratedPortApk,
                                    onGoToSettings = onGoToSettings,
                                    onCopyYaml = onCopyYaml,
                                    onShareYaml = onShareYaml,
                                    onCopyFile = onCopyFile,
                                    onSharePort = onSharePort
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "direct_code_input_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pick_code_file_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_pick_code_file))
                                }

                                if (directCodeContent.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = onClearDirectCode,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("clear_direct_code_button")
                                    ) {
                                        Text(stringResource(R.string.action_clear))
                                    }
                                }
                            }

                            if (directCodeFileName.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.direct_code_selected_file, directCodeFileName),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = directCodeTitle,
                                onValueChange = onDirectCodeTitleChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("direct_code_title_input"),
                                label = { Text(stringResource(R.string.direct_code_title_label)) },
                                placeholder = { Text(stringResource(R.string.direct_code_title_placeholder)) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp)
                            )

                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = directCodeContent,
                                    onValueChange = onDirectCodeContentChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .testTag("direct_code_editor_input"),
                                    label = { Text(stringResource(R.string.direct_code_input_label)) },
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.direct_code_input_placeholder),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            )
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                        }
                    }
                }

                item(key = "direct_code_port_card") {
                    AiAndroidPortCard(
                        aiPortState = directPortState,
                        cloudBuildState = cloudBuildState,
                        hasGitHubToken = hasGitHubToken,
                        onGeneratePort = {
                            focusManager.clearFocus()
                            onGenerateDirectCodePort()
                        },
                        onBuildGeneratedPortApk = onBuildGeneratedPortApk,
                        onGoToSettings = onGoToSettings,
                        onCopyFile = onCopyFile,
                        onSharePort = onSharePort
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

private fun readTextFileFromUri(context: android.content.Context, uri: Uri): Pair<String, String>? {
    return runCatching {
        var displayName = "code_file.txt"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && cursor.moveToFirst()) {
                displayName = cursor.getString(nameIdx) ?: displayName
            }
        }
        val maxBytes = 24_000
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(buffer, total, maxBytes - total)
                if (read <= 0) break
                total += read
            }
            buffer.copyOf(total)
        } ?: return null

        if (bytes.isEmpty()) return null
        // Reject binary files containing NUL bytes
        val sampleLimit = bytes.size.coerceAtMost(512)
        for (i in 0 until sampleLimit) {
            if (bytes[i] == 0.toByte()) return null
        }
        val text = String(bytes, Charsets.UTF_8)
        displayName to text
    }.getOrNull()
}

@Composable
private fun HeroBannerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            val context = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(R.drawable.img_forge_hero_1797384252445)
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.cd_hero_art),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.inspector_hero_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.inspector_hero_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.84f)
                )
            }
        }
    }
}

@Composable
private fun ScanningProgressCard(step: InspectionStep) {
    val (labelRes, progress) = when (step) {
        InspectionStep.FetchingRepo -> R.string.scanning_step_repo to 0.35f
        InspectionStep.ScanningTree -> R.string.scanning_step_tree to 0.7f
        InspectionStep.CheckingReleases -> R.string.scanning_step_releases to 0.92f
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scanning_progress_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Radar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun ErrorMessageCard(message: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inspect_error_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
