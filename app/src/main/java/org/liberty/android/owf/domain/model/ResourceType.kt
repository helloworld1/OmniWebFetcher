package org.liberty.android.owf.domain.model

enum class ResourceType(
    val label: String,
    val folderName: String,
    val defaultMimeType: String,
    val defaultExtension: String
) {
    FAVICON(
        label = "Favicon",
        folderName = "favicon",
        defaultMimeType = "image/x-icon",
        defaultExtension = "ico"
    ),
    IMAGE(
        label = "Image",
        folderName = "image",
        defaultMimeType = "image/png",
        defaultExtension = "png"
    ),
    VIDEO(
        label = "Video",
        folderName = "video",
        defaultMimeType = "video/mp4",
        defaultExtension = "mp4"
    ),
    AUDIO(
        label = "Audio",
        folderName = "audio",
        defaultMimeType = "audio/mpeg",
        defaultExtension = "mp3"
    ),
    JAVASCRIPT(
        label = "JavaScript",
        folderName = "javascript",
        defaultMimeType = "application/javascript",
        defaultExtension = "js"
    ),
    HTML(
        label = "HTML",
        folderName = "html",
        defaultMimeType = "text/html",
        defaultExtension = "html"
    )
}
