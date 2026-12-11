package org.liberty.android.owf.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.liberty.android.owf.data.export.SafExportManager
import org.liberty.android.owf.data.network.OkHttpResourceFetcher
import org.liberty.android.owf.data.prefs.RecentUrlStore
import org.liberty.android.owf.data.repository.WebFetchRepository
import org.liberty.android.owf.domain.model.ExportProgress
import org.liberty.android.owf.domain.model.FetchResult
import org.liberty.android.owf.domain.model.FilterState
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SortOrder
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.FilenameSanitizer
import org.liberty.android.owf.domain.util.ResourceFilterEngine
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class MainUiState(
    val urlInput: String = "",
    val recentUrls: List<String> = emptyList(),
    val renderJs: Boolean = false,
    val isFetching: Boolean = false,
    val fetchStatusText: String = "",
    val fetchError: String? = null,
    val fetchResult: FetchResult? = null,
    val filterState: FilterState = FilterState(),
    val filteredResources: List<WebResource> = emptyList(),
    val typeCounts: Map<ResourceType, Int> = ResourceType.entries.associateWith { 0 },
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val previewResource: WebResource? = null,
    val activeExportProgress: ExportProgress? = null,
    val pendingSingleDownload: WebResource? = null,
    val snackbarMessage: String? = null,
    val showAbout: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = WebFetchRepository(application)
    private val recentUrlStore = RecentUrlStore(application)
    val resourceFetcher = OkHttpResourceFetcher()
    private val exportManager = SafExportManager(application, resourceFetcher)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var exportJob: Job? = null

    init {
        viewModelScope.launch {
            recentUrlStore.recentUrlsFlow.collect { urls ->
                _uiState.update { it.copy(recentUrls = urls) }
            }
        }
        viewModelScope.launch {
            recentUrlStore.renderJsFlow.collect { enabled ->
                _uiState.update { it.copy(renderJs = enabled) }
            }
        }
    }

    fun onUrlChanged(newUrl: String) {
        _uiState.update { it.copy(urlInput = newUrl, fetchError = null) }
    }

    fun onSelectRecentUrl(url: String) {
        _uiState.update { it.copy(urlInput = url, fetchError = null) }
        fetch(urlOverride = url)
    }

    fun onClearRecentUrls() {
        viewModelScope.launch {
            recentUrlStore.clearRecentUrls()
        }
    }

    fun onRenderJsToggled(enabled: Boolean) {
        _uiState.update { it.copy(renderJs = enabled) }
        viewModelScope.launch {
            recentUrlStore.setRenderJs(enabled)
        }
    }

    fun fetch(urlOverride: String? = null) {
        val raw = urlOverride ?: _uiState.value.urlInput
        val normalized = UrlNormalizer.normalizeUserInput(raw)
        if (normalized == null) {
            _uiState.update {
                it.copy(fetchError = "Please enter a valid http:// or https:// web address.")
            }
            return
        }

        fetchJob?.cancel()
        val renderJs = _uiState.value.renderJs

        _uiState.update {
            it.copy(
                urlInput = normalized,
                isFetching = true,
                fetchStatusText = if (renderJs) "Starting browser capture…" else "Connecting…",
                fetchError = null,
                selectionMode = false,
                selectedIds = emptySet()
            )
        }

        fetchJob = viewModelScope.launch {
            try {
                recentUrlStore.addRecentUrl(normalized)
                val result = repository.fetchResources(
                    normalizedUrl = normalized,
                    renderJs = renderJs,
                    onStatusUpdate = { status ->
                        _uiState.update { it.copy(fetchStatusText = status) }
                    }
                )

                _uiState.update { state ->
                    val filtered = ResourceFilterEngine.filterAndSort(result.resources, state.filterState)
                    val counts = ResourceFilterEngine.countByType(result.resources)
                    state.copy(
                        isFetching = false,
                        fetchStatusText = "",
                        fetchError = null,
                        fetchResult = result,
                        filteredResources = filtered,
                        typeCounts = counts
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(isFetching = false, fetchStatusText = "")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isFetching = false,
                        fetchStatusText = "",
                        fetchError = e.message ?: "Failed to fetch resources from $normalized"
                    )
                }
            }
        }
    }

    fun cancelFetch() {
        fetchJob?.cancel()
        fetchJob = null
        _uiState.update { it.copy(isFetching = false, fetchStatusText = "") }
    }

    fun finishJsCaptureEarly() {
        repository.finishJsCaptureEarly()
    }

    fun onSelectAllTypes() {
        updateFilter { it.copy(selectedTypes = emptySet()) }
    }

    fun onToggleTypeFilter(type: ResourceType) {
        updateFilter { current ->
            val next = current.selectedTypes.toMutableSet()
            if (type in next) {
                next.remove(type)
            } else {
                next.add(type)
            }
            // If every single type was individually checked, simplify back to "All"
            val normalizedSet = if (next.size == ResourceType.entries.size) emptySet() else next
            current.copy(selectedTypes = normalizedSet)
        }
    }

    fun onSearchQueryChanged(query: String) {
        updateFilter { it.copy(query = query) }
    }

    fun onSortOrderChanged(order: SortOrder) {
        updateFilter { it.copy(sortOrder = order) }
    }

    private fun updateFilter(transform: (FilterState) -> FilterState) {
        _uiState.update { state ->
            val nextFilter = transform(state.filterState)
            val allResources = state.fetchResult?.resources.orEmpty()
            val filtered = ResourceFilterEngine.filterAndSort(allResources, nextFilter)
            val validIds = allResources.map { it.id }.toSet()
            state.copy(
                filterState = nextFilter,
                filteredResources = filtered,
                selectedIds = state.selectedIds.intersect(validIds)
            )
        }
    }

    fun toggleSelectionMode() {
        _uiState.update { state ->
            val nextMode = !state.selectionMode
            state.copy(
                selectionMode = nextMode,
                selectedIds = if (nextMode) state.selectedIds else emptySet()
            )
        }
    }

    fun toggleItemSelection(id: String) {
        _uiState.update { state ->
            val next = state.selectedIds.toMutableSet()
            if (id in next) next.remove(id) else next.add(id)
            state.copy(selectionMode = true, selectedIds = next)
        }
    }

    fun selectAllFiltered() {
        _uiState.update { state ->
            state.copy(
                selectionMode = true,
                selectedIds = state.filteredResources.map { it.id }.toSet()
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
    }

    fun openPreview(resource: WebResource) {
        _uiState.update { it.copy(previewResource = resource) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewResource = null) }
    }

    fun prepareSingleDownload(resource: WebResource) {
        _uiState.update { it.copy(pendingSingleDownload = resource) }
    }

    fun clearPendingSingleDownload() {
        _uiState.update { it.copy(pendingSingleDownload = null) }
    }

    fun startSingleExport(resource: WebResource, targetUri: Uri) {
        _uiState.update { it.copy(pendingSingleDownload = null) }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            try {
                val result = exportManager.exportSingle(resource, targetUri) { progress ->
                    _uiState.update { it.copy(activeExportProgress = progress) }
                }
                if (result.failedItems.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            activeExportProgress = null,
                            snackbarMessage = result.summaryMessage ?: "Download complete"
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(activeExportProgress = null, snackbarMessage = "Download cancelled")
                }
            }
        }
    }

    fun targetResourcesForBatch(): List<WebResource> {
        val state = _uiState.value
        return if (state.selectionMode && state.selectedIds.isNotEmpty()) {
            state.filteredResources.filter { it.id in state.selectedIds }
        } else {
            state.filteredResources
        }
    }

    fun suggestedZipFilename(): String {
        val host = UrlNormalizer.extractHost(_uiState.value.fetchResult?.finalUrl ?: _uiState.value.urlInput)
            ?.let { FilenameSanitizer.sanitizeFilename(it, maxLength = 40) }
            ?: "web"
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        return "owf_${host}_$ts.zip"
    }

    fun startFolderExport(treeUri: Uri) {
        val targets = targetResourcesForBatch()
        if (targets.isEmpty()) {
            showMessage("No items to download.")
            return
        }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            try {
                exportManager.exportAllToFolder(targets, treeUri) { progress ->
                    _uiState.update { it.copy(activeExportProgress = progress) }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(activeExportProgress = null, snackbarMessage = "Batch download cancelled")
                }
            }
        }
    }

    fun startZipExport(zipUri: Uri) {
        val targets = targetResourcesForBatch()
        if (targets.isEmpty()) {
            showMessage("No items to export.")
            return
        }
        val sourceUrl = _uiState.value.fetchResult?.finalUrl ?: _uiState.value.urlInput
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            try {
                exportManager.exportAllAsZip(targets, sourceUrl, zipUri) { progress ->
                    _uiState.update { it.copy(activeExportProgress = progress) }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(activeExportProgress = null, snackbarMessage = "ZIP export cancelled")
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(activeExportProgress = null) }
    }

    fun dismissExportSummary() {
        _uiState.update { it.copy(activeExportProgress = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun openAbout() {
        _uiState.update { it.copy(showAbout = true) }
    }

    fun closeAbout() {
        _uiState.update { it.copy(showAbout = false) }
    }
}
