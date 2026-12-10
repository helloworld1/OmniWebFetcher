package org.liberty.android.owf.domain.model

enum class SortOrder(val label: String) {
    DEFAULT("Default"),
    TYPE("Type"),
    NAME("Name"),
    SIZE("Size")
}

data class FilterState(
    val selectedTypes: Set<ResourceType> = emptySet(),
    val query: String = "",
    val sortOrder: SortOrder = SortOrder.DEFAULT
) {
    val isAllSelected: Boolean
        get() = selectedTypes.isEmpty()
}

data class FetchResult(
    val requestedUrl: String,
    val finalUrl: String,
    val pageTitle: String?,
    val resources: List<WebResource>,
    val usedJsRendering: Boolean,
    val warnings: List<String> = emptyList()
)

enum class ExportMode(val label: String) {
    SINGLE("Download"),
    FOLDER("Save to Folder"),
    ZIP("Export ZIP")
}

data class FailedExportItem(
    val displayName: String,
    val url: String,
    val reason: String
)

data class ExportProgress(
    val mode: ExportMode,
    val completed: Int,
    val total: Int,
    val currentFileName: String,
    val isFinished: Boolean = false,
    val succeededCount: Int = 0,
    val failedItems: List<FailedExportItem> = emptyList(),
    val summaryMessage: String? = null
)
