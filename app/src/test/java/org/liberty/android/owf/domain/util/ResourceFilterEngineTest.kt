package org.liberty.android.owf.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.liberty.android.owf.domain.model.FilterState
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SortOrder
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource

class ResourceFilterEngineTest {

    private val sampleResources = listOf(
        WebResource("1", "https://example.com/favicon.ico", ResourceType.FAVICON, "favicon.ico", SourceOrigin.STATIC_HTML, "image/x-icon", sizeBytes = 1024, referrerUrl = "https://example.com"),
        WebResource("2", "https://example.com/hero.png", ResourceType.IMAGE, "hero.png", SourceOrigin.STATIC_HTML, "image/png", sizeBytes = 50_000, referrerUrl = "https://example.com"),
        WebResource("3", "https://example.com/intro.mp4", ResourceType.VIDEO, "intro.mp4", SourceOrigin.STATIC_HTML, "video/mp4", sizeBytes = 2_000_000, referrerUrl = "https://example.com"),
        WebResource("4", "https://example.com/app.js", ResourceType.JAVASCRIPT, "app.js", SourceOrigin.STATIC_HTML, "application/javascript", sizeBytes = 12_000, referrerUrl = "https://example.com"),
        WebResource("5", "https://example.com/", ResourceType.HTML, "index.html", SourceOrigin.STATIC_HTML, "text/html", sizeBytes = 4_000, referrerUrl = "https://example.com"),
        WebResource("6", "https://example.com/theme.mp3", ResourceType.AUDIO, "theme.mp3", SourceOrigin.STATIC_HTML, "audio/mpeg", sizeBytes = 400_000, referrerUrl = "https://example.com")
    )

    @Test
    fun filterAndSort_supportsAllAndMultiSelectUnionAndSearch() {
        assertEquals(6, ResourceFilterEngine.filterAndSort(sampleResources, FilterState()).size)

        val multi = ResourceFilterEngine.filterAndSort(
            sampleResources,
            FilterState(selectedTypes = setOf(ResourceType.FAVICON, ResourceType.VIDEO, ResourceType.AUDIO))
        )
        assertEquals(listOf("favicon.ico", "intro.mp4", "theme.mp3"), multi.map { it.displayName })

        val searched = ResourceFilterEngine.filterAndSort(
            sampleResources,
            FilterState(query = "mp4")
        )
        assertEquals(listOf("intro.mp4"), searched.map { it.displayName })

        val audioOnly = ResourceFilterEngine.filterAndSort(
            sampleResources,
            FilterState(selectedTypes = setOf(ResourceType.AUDIO))
        )
        assertEquals(listOf("theme.mp3"), audioOnly.map { it.displayName })

        val sortedBySize = ResourceFilterEngine.filterAndSort(
            sampleResources,
            FilterState(sortOrder = SortOrder.SIZE)
        )
        assertEquals("intro.mp4", sortedBySize.first().displayName)
        assertEquals("favicon.ico", sortedBySize.last().displayName)
    }

    @Test
    fun countByType_countsEveryCategory() {
        val counts = ResourceFilterEngine.countByType(sampleResources)
        assertEquals(1, counts[ResourceType.FAVICON])
        assertEquals(1, counts[ResourceType.IMAGE])
        assertEquals(1, counts[ResourceType.VIDEO])
        assertEquals(1, counts[ResourceType.AUDIO])
        assertEquals(1, counts[ResourceType.JAVASCRIPT])
        assertEquals(1, counts[ResourceType.HTML])
    }
}
