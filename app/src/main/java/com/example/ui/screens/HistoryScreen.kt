package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ConvertVerdict
import com.example.domain.RepoInspectionReport
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun HistoryScreen(
    items: List<RepoInspectionReport>,
    selectedFilter: ConvertVerdict?,
    onSelectFilter: (ConvertVerdict?) -> Unit,
    onSelectReport: (RepoInspectionReport) -> Unit,
    onDeleteItem: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == null,
                        onClick = { onSelectFilter(null) },
                        label = { Text(stringResource(R.string.filter_all)) },
                        modifier = Modifier.testTag("filter_chip_all")
                    )
                    FilterChip(
                        selected = selectedFilter == ConvertVerdict.CONVERTIBLE,
                        onClick = { onSelectFilter(ConvertVerdict.CONVERTIBLE) },
                        label = { Text(stringResource(R.string.filter_convertible)) },
                        modifier = Modifier.testTag("filter_chip_convertible")
                    )
                    FilterChip(
                        selected = selectedFilter == ConvertVerdict.WEB_WRAPPABLE,
                        onClick = { onSelectFilter(ConvertVerdict.WEB_WRAPPABLE) },
                        label = { Text(stringResource(R.string.filter_web)) },
                        modifier = Modifier.testTag("filter_chip_web")
                    )
                    FilterChip(
                        selected = selectedFilter == ConvertVerdict.NOT_CONVERTIBLE,
                        onClick = { onSelectFilter(ConvertVerdict.NOT_CONVERTIBLE) },
                        label = { Text(stringResource(R.string.filter_not_convertible)) },
                        modifier = Modifier.testTag("filter_chip_not_convertible")
                    )
                }
            }

            if (items.isEmpty()) {
                EmptyStateBlock(
                    title = stringResource(R.string.history_empty_title),
                    subtitle = stringResource(R.string.history_empty_subtitle)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items, key = { it.fullName }) { report ->
                        HistoryRepoCard(
                            report = report,
                            onClick = { onSelectReport(report) },
                            onDelete = { onDeleteItem(report.fullName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRepoCard(
    report: RepoInspectionReport,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val (accent, icon, badgeText) = when (report.verdict) {
        ConvertVerdict.CONVERTIBLE -> Triple(
            MaterialTheme.colorScheme.primary,
            Icons.Filled.Verified,
            stringResource(R.string.filter_convertible)
        )
        ConvertVerdict.WEB_WRAPPABLE -> Triple(
            MaterialTheme.colorScheme.tertiary,
            Icons.Filled.Warning,
            stringResource(R.string.filter_web)
        )
        ConvertVerdict.NOT_CONVERTIBLE -> Triple(
            MaterialTheme.colorScheme.error,
            Icons.Filled.Cancel,
            stringResource(R.string.filter_not_convertible)
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("history_item_${report.fullName}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = badgeText,
                tint = accent,
                modifier = Modifier.size(28.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = report.fullName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = report.frameworkLabelAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (report.releaseApks.isNotEmpty()) {
                        Text(
                            text = "${report.releaseApks.size} APK",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_history_${report.fullName}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_item),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
