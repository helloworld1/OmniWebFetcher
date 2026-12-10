package org.liberty.android.owf.domain.util

import org.liberty.android.owf.domain.model.FilterState
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SortOrder
import org.liberty.android.owf.domain.model.WebResource

object ResourceFilterEngine {

    fun filterAndSort(
        resources: List<WebResource>,
        filterState: FilterState
    ): List<WebResource> {
        val query = filterState.query.trim().lowercase()

        val filtered = resources.filter { item ->
            val typeMatch = filterState.isAllSelected || item.type in filterState.selectedTypes
            val queryMatch = query.isEmpty() ||
                item.displayName.lowercase().contains(query) ||
                item.url.lowercase().contains(query) ||
                (item.mimeType?.lowercase()?.contains(query) == true) ||
                item.type.label.lowercase().contains(query)
            typeMatch && queryMatch
        }

        return when (filterState.sortOrder) {
            SortOrder.DEFAULT -> filtered
            SortOrder.TYPE -> filtered.sortedWith(
                compareBy<WebResource> { it.type.ordinal }.thenBy { it.displayName.lowercase() }
            )
            SortOrder.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            SortOrder.SIZE -> filtered.sortedByDescending {
                it.sizeBytes ?: it.inlineContent?.length?.toLong() ?: -1L
            }
        }
    }

    fun countByType(resources: List<WebResource>): Map<ResourceType, Int> {
        val counts = mutableMapOf<ResourceType, Int>()
        ResourceType.entries.forEach { counts[it] = 0 }
        resources.forEach { res ->
            counts[res.type] = (counts[res.type] ?: 0) + 1
        }
        return counts
    }
}
