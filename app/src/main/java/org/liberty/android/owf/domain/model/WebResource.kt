package org.liberty.android.owf.domain.model

enum class SourceOrigin(val badgeLabel: String) {
    STATIC_HTML("HTML"),
    CSS_RULE("CSS"),
    WEB_MANIFEST("Manifest"),
    WEBVIEW_NETWORK("Network"),
    WEBVIEW_DOM("DOM"),
    INLINE("Inline")
}

data class WebResource(
    val id: String,
    val url: String,
    val type: ResourceType,
    val displayName: String,
    val sourceOrigin: SourceOrigin,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val inlineContent: String? = null,
    val posterUrl: String? = null,
    val dimensions: String? = null,
    val isStream: Boolean = false,
    val referrerUrl: String
) {
    val isInline: Boolean
        get() = sourceOrigin == SourceOrigin.INLINE ||
            url.startsWith("data:", ignoreCase = true) ||
            (inlineContent != null && !url.startsWith("http", ignoreCase = true))

    val effectiveMimeType: String
        get() = mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: type.defaultMimeType
}
