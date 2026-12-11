package org.liberty.android.owf.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Html
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.ui.theme.badgeColorsFor

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ResourceListItem(
    resource: WebResource,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onPreviewClick: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val badgeColors = badgeColorsFor(resource.type, isDark)

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelect() else onClick()
                },
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() }
                )
                Spacer(modifier = Modifier.width(4.dp))
            }

            ResourceThumbnail(
                resource = resource,
                badgeContainer = badgeColors.container,
                badgeContent = badgeColors.content
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = resource.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = if (resource.isInline && !resource.url.startsWith("http", true)) {
                        "${resource.sourceOrigin.badgeLabel} content • ${resource.url.take(60)}"
                    } else {
                        resource.url
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if ((resource.type == ResourceType.JAVASCRIPT || resource.type == ResourceType.HTML) &&
                    !resource.inlineContent.isNullOrBlank()
                ) {
                    val snippet = remember(resource.inlineContent) {
                        resource.inlineContent
                            .lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(2)
                            .joinToString(" ")
                            .take(140)
                    }
                    if (snippet.isNotEmpty()) {
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MetaPill(
                        text = resource.type.label,
                        container = badgeColors.container,
                        content = badgeColors.content
                    )
                    if (resource.isStream) {
                        MetaPill(
                            text = "Stream",
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (resource.isInline) {
                        MetaPill(
                            text = "Inline",
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    resource.dimensions?.let { dims ->
                        MetaPill(
                            text = dims,
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            content = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    resource.sizeBytes?.let { bytes ->
                        MetaPill(
                            text = formatByteCount(bytes),
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            content = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    resource.mimeType?.substringBefore(';')?.trim()?.let { mime ->
                        if (mime.isNotEmpty()) {
                            MetaPill(
                                text = mime,
                                container = MaterialTheme.colorScheme.surfaceVariant,
                                content = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onPreviewClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = "Preview",
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDownloadClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Download",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ResourceThumbnail(
    resource: WebResource,
    badgeContainer: Color,
    badgeContent: Color
) {
    val context = LocalContext.current
    val imageRequest = remember(resource.id, resource.url, resource.posterUrl) {
        CoilRequestHelper.buildImageRequest(context, resource)
    }
    var loadFailed by remember(resource.id) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(badgeContainer),
        contentAlignment = Alignment.Center
    ) {
        when (resource.type) {
            ResourceType.IMAGE, ResourceType.FAVICON -> {
                CheckerboardBackground(modifier = Modifier.fillMaxSize(), cellSize = 7.dp)
                if (imageRequest != null && !loadFailed) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = resource.displayName,
                        contentScale = if (resource.type == ResourceType.FAVICON) {
                            ContentScale.Fit
                        } else {
                            ContentScale.Crop
                        },
                        onError = { loadFailed = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (resource.type == ResourceType.FAVICON) 6.dp else 0.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (resource.type == ResourceType.FAVICON) {
                            Icons.Outlined.Public
                        } else {
                            Icons.Outlined.BrokenImage
                        },
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            ResourceType.VIDEO -> {
                if (imageRequest != null && !loadFailed) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = resource.displayName,
                        contentScale = ContentScale.Crop,
                        onError = { loadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Videocam,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            ResourceType.AUDIO -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Audiotrack,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "AUDIO",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent
                    )
                }
            }

            ResourceType.JAVASCRIPT -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Code,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "JS",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent
                    )
                }
            }

            ResourceType.HTML -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Html,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "HTML",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaPill(
    text: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = container
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

fun formatByteCount(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.1f MB".format(mb)
}
