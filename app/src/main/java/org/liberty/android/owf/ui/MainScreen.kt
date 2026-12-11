package org.liberty.android.owf.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.liberty.android.owf.data.network.ResourceFetcher
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SortOrder
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.FilenameSanitizer
import org.liberty.android.owf.ui.components.ExportBottomBar
import org.liberty.android.owf.ui.components.ExportProgressDialog
import org.liberty.android.owf.ui.components.FilterAndSearchBar
import org.liberty.android.owf.ui.components.ResourceListItem
import org.liberty.android.owf.ui.components.UrlInputSection
import org.liberty.android.owf.ui.preview.AudioPreviewDialog
import org.liberty.android.owf.ui.preview.CodePreviewDialog
import org.liberty.android.owf.ui.preview.ImagePreviewDialog
import org.liberty.android.owf.ui.preview.VideoPreviewDialog

@Composable
fun MainScreen(
    viewModel: MainViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // SAF launcher for individual file download (supports per-item dynamic MIME type)
    val singleCreateDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val pending = state.pendingSingleDownload
        viewModel.clearPendingSingleDownload()
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null && pending != null) {
                viewModel.startSingleExport(pending, uri)
            }
        }
    }

    // SAF launcher for saving all items to a chosen directory
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.startFolderExport(treeUri)
        }
    }

    // SAF launcher for creating a ZIP archive
    val zipCreateDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { zipUri ->
                viewModel.startZipExport(zipUri)
            }
        }
    }

    fun launchSingleSafPicker(resource: WebResource) {
        viewModel.prepareSingleDownload(resource)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = resource.effectiveMimeType
            putExtra(Intent.EXTRA_TITLE, FilenameSanitizer.deriveFilename(resource))
        }
        singleCreateDocumentLauncher.launch(intent)
    }

    fun launchZipSafPicker() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, viewModel.suggestedZipFilename())
        }
        zipCreateDocumentLauncher.launch(intent)
    }

    val batchTargets = remember(state.filteredResources, state.selectionMode, state.selectedIds) {
        viewModel.targetResourcesForBatch()
    }

    MainScreenContent(
        state = state,
        resourceFetcher = viewModel.resourceFetcher,
        batchTargetCount = batchTargets.size,
        onUrlChanged = viewModel::onUrlChanged,
        onFetchClick = { viewModel.fetch() },
        onCancelFetch = viewModel::cancelFetch,
        onFinishCaptureEarly = viewModel::finishJsCaptureEarly,
        onRenderJsToggled = viewModel::onRenderJsToggled,
        onSelectRecentUrl = viewModel::onSelectRecentUrl,
        onClearRecentUrls = viewModel::onClearRecentUrls,
        onSelectAllTypes = viewModel::onSelectAllTypes,
        onToggleType = viewModel::onToggleTypeFilter,
        onQueryChanged = viewModel::onSearchQueryChanged,
        onSortChanged = viewModel::onSortOrderChanged,
        onToggleSelectionMode = viewModel::toggleSelectionMode,
        onSelectAllFiltered = viewModel::selectAllFiltered,
        onClearSelection = viewModel::clearSelection,
        onToggleItemSelection = viewModel::toggleItemSelection,
        onOpenPreview = viewModel::openPreview,
        onClosePreview = viewModel::closePreview,
        onDownloadSingle = ::launchSingleSafPicker,
        onSaveAllToFolder = { folderPickerLauncher.launch(null) },
        onSaveAllAsZip = ::launchZipSafPicker,
        onCancelExport = viewModel::cancelExport,
        onDismissExportSummary = viewModel::dismissExportSummary,
        onShowMessage = viewModel::showMessage,
        onClearSnackbar = viewModel::clearSnackbar,
        onOpenAbout = viewModel::openAbout,
        onCloseAbout = viewModel::closeAbout
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MainScreenContent(
    state: MainUiState,
    resourceFetcher: ResourceFetcher,
    batchTargetCount: Int = if (state.selectionMode && state.selectedIds.isNotEmpty()) {
        state.filteredResources.count { it.id in state.selectedIds }
    } else {
        state.filteredResources.size
    },
    onUrlChanged: (String) -> Unit = {},
    onFetchClick: () -> Unit = {},
    onCancelFetch: () -> Unit = {},
    onFinishCaptureEarly: () -> Unit = {},
    onRenderJsToggled: (Boolean) -> Unit = {},
    onSelectRecentUrl: (String) -> Unit = {},
    onClearRecentUrls: () -> Unit = {},
    onSelectAllTypes: () -> Unit = {},
    onToggleType: (ResourceType) -> Unit = {},
    onQueryChanged: (String) -> Unit = {},
    onSortChanged: (SortOrder) -> Unit = {},
    onToggleSelectionMode: () -> Unit = {},
    onSelectAllFiltered: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleItemSelection: (String) -> Unit = {},
    onOpenPreview: (WebResource) -> Unit = {},
    onClosePreview: () -> Unit = {},
    onDownloadSingle: (WebResource) -> Unit = {},
    onSaveAllToFolder: () -> Unit = {},
    onSaveAllAsZip: () -> Unit = {},
    onCancelExport: () -> Unit = {},
    onDismissExportSummary: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onClearSnackbar: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onCloseAbout: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearSnackbar()
        }
    }

    val isSelectionSubset = state.selectionMode && state.selectedIds.isNotEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "OmniWebFetcher",
                                style = MaterialTheme.typography.titleLarge
                            )
                            state.fetchResult?.let { result ->
                                val subtitle = result.pageTitle ?: result.finalUrl
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.fetchResult != null && !state.isFetching) {
                            IconButton(onClick = onFetchClick) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Re-fetch URL"
                                )
                            }
                        }
                        IconButton(onClick = onOpenAbout) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "About"
                            )
                        }
                    }
                )
            },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (state.fetchResult != null) {
                ExportBottomBar(
                    targetCount = batchTargetCount,
                    isSelectionSubset = isSelectionSubset,
                    enabled = !state.isFetching && state.activeExportProgress == null,
                    onSaveAllToFolder = onSaveAllToFolder,
                    onSaveAllAsZip = onSaveAllAsZip
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UrlInputSection(
                urlInput = state.urlInput,
                recentUrls = state.recentUrls,
                renderJs = state.renderJs,
                isFetching = state.isFetching,
                onUrlChanged = onUrlChanged,
                onFetchClick = onFetchClick,
                onCancelClick = onCancelFetch,
                onFinishCaptureEarly = onFinishCaptureEarly,
                onRenderJsToggled = onRenderJsToggled,
                onSelectRecentUrl = onSelectRecentUrl,
                onClearRecentUrls = onClearRecentUrls
            )

            if (state.isFetching) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = state.fetchStatusText.ifBlank { "Fetching…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            state.fetchError?.let { errorMsg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            val fetchResult = state.fetchResult
            if (fetchResult != null) {
                FilterAndSearchBar(
                    filterState = state.filterState,
                    totalCount = fetchResult.resources.size,
                    typeCounts = state.typeCounts,
                    selectionMode = state.selectionMode,
                    selectedCount = state.selectedIds.size,
                    onSelectAllTypes = onSelectAllTypes,
                    onToggleType = onToggleType,
                    onQueryChanged = onQueryChanged,
                    onSortChanged = onSortChanged,
                    onToggleSelectionMode = onToggleSelectionMode,
                    onSelectAllFiltered = onSelectAllFiltered,
                    onClearSelection = onClearSelection
                )

                if (state.filteredResources.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No resources match the current filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.filteredResources, key = { it.id }) { resource ->
                            ResourceListItem(
                                resource = resource,
                                selectionMode = state.selectionMode,
                                isSelected = resource.id in state.selectedIds,
                                onClick = { onOpenPreview(resource) },
                                onLongClick = { onToggleItemSelection(resource.id) },
                                onToggleSelect = { onToggleItemSelection(resource.id) },
                                onPreviewClick = { onOpenPreview(resource) },
                                onDownloadClick = { onDownloadSingle(resource) }
                            )
                        }
                    }
                }
            } else if (!state.isFetching) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TravelExplore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = "Inspect & Download Web Assets",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Enter any URL above and tap Fetch to inspect favicons, images, videos, audio, JavaScript, and HTML.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "https://example.com",
                                "https://en.wikipedia.org",
                                "https://developer.android.com"
                            ).forEach { sample ->
                                AssistChip(
                                    onClick = { onSelectRecentUrl(sample) },
                                    label = { Text(sample.removePrefix("https://")) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Language,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Resource Preview Modal
    state.previewResource?.let { resource ->
        when (resource.type) {
            ResourceType.IMAGE, ResourceType.FAVICON -> {
                ImagePreviewDialog(
                    resource = resource,
                    onDismiss = onClosePreview,
                    onCopyUrl = { url ->
                        @Suppress("DEPRECATION")
                        clipboardManager.setText(AnnotatedString(url))
                        onShowMessage("URL copied to clipboard")
                    },
                    onDownloadClick = { item -> onDownloadSingle(item) }
                )
            }
            ResourceType.VIDEO -> {
                VideoPreviewDialog(
                    resource = resource,
                    onDismiss = onClosePreview,
                    onCopyUrl = { url ->
                        @Suppress("DEPRECATION")
                        clipboardManager.setText(AnnotatedString(url))
                        onShowMessage("URL copied to clipboard")
                    },
                    onDownloadClick = { item -> onDownloadSingle(item) }
                )
            }
            ResourceType.AUDIO -> {
                AudioPreviewDialog(
                    resource = resource,
                    onDismiss = onClosePreview,
                    onCopyUrl = { url ->
                        @Suppress("DEPRECATION")
                        clipboardManager.setText(AnnotatedString(url))
                        onShowMessage("URL copied to clipboard")
                    },
                    onDownloadClick = { item -> onDownloadSingle(item) }
                )
            }
            ResourceType.JAVASCRIPT, ResourceType.HTML -> {
                CodePreviewDialog(
                    resource = resource,
                    fetcher = resourceFetcher,
                    onDismiss = onClosePreview,
                    onCopyText = { text ->
                        @Suppress("DEPRECATION")
                        clipboardManager.setText(AnnotatedString(text))
                        onShowMessage("Copied to clipboard")
                    },
                    onDownloadClick = { item -> onDownloadSingle(item) }
                )
            }
        }
    }

    // Export Progress & Summary Modal
    state.activeExportProgress?.let { progress ->
        ExportProgressDialog(
            progress = progress,
            onCancel = onCancelExport,
            onDismiss = onDismissExportSummary
        )
    }

    if (state.showAbout) {
        AboutScreen(onBack = onCloseAbout)
    }
    }
}
