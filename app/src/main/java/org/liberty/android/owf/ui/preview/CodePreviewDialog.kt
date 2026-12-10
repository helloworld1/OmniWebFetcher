package org.liberty.android.owf.ui.preview

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.liberty.android.owf.data.network.ResourceFetcher
import org.liberty.android.owf.data.network.TextPreviewResult
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.ui.theme.CodeTextStyle

@Composable
fun CodePreviewDialog(
    resource: WebResource,
    fetcher: ResourceFetcher,
    onDismiss: () -> Unit,
    onCopyText: (String) -> Unit,
    onDownloadClick: (WebResource) -> Unit
) {
    var previewResult by remember(resource.id) { mutableStateOf<TextPreviewResult?>(null) }
    var loadError by remember(resource.id) { mutableStateOf<String?>(null) }
    var isLoading by remember(resource.id) { mutableStateOf(true) }
    var wordWrap by remember { mutableStateOf(true) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    LaunchedEffect(resource.id) {
        isLoading = true
        loadError = null
        try {
            previewResult = fetcher.fetchTextPreview(resource)
        } catch (e: Exception) {
            loadError = e.message ?: "Failed to load content"
        } finally {
            isLoading = false
        }
    }

    val lines = remember(previewResult?.text) {
        previewResult?.text?.split('\n') ?: emptyList()
    }
    val matchCount = remember(lines, findQuery) {
        if (findQuery.isBlank()) 0
        else lines.sumOf { line ->
            Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE).findAll(line).count()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = resource.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = resource.effectiveMimeType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showFindBar = !showFindBar }) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Find in code",
                            tint = if (showFindBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = { wordWrap = !wordWrap }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.WrapText,
                            contentDescription = "Toggle word wrap",
                            tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close preview"
                        )
                    }
                }

                if (showFindBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    text = "Find in code…",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )
                        if (findQuery.isNotBlank()) {
                            Text(
                                text = "$matchCount match(es)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (previewResult?.isTruncated == true) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Preview truncated at 512 KB for smooth viewing. Download saves the full file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                HorizontalDivider()

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        loadError != null -> {
                            Text(
                                text = loadError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp)
                            )
                        }
                        else -> {
                            val hScroll = rememberScrollState()
                            val listModifier = if (wordWrap) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(hScroll)
                            }
                            val isHtml = resource.type == ResourceType.HTML
                            LazyColumn(
                                modifier = listModifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                itemsIndexed(lines) { idx, line ->
                                    val highlighted = remember(line, findQuery, isHtml) {
                                        highlightCodeLine(line, isHtml = isHtml, searchQuery = findQuery)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}".padStart(4, ' '),
                                            style = CodeTextStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.padding(end = 10.dp)
                                        )
                                        Text(
                                            text = highlighted,
                                            style = CodeTextStyle,
                                            softWrap = wordWrap
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val textToCopy = previewResult?.text ?: resource.url
                            onCopyText(textToCopy)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (previewResult != null) "Copy Code" else "Copy URL")
                    }
                    Button(
                        onClick = { onDownloadClick(resource) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download")
                    }
                }
            }
        }
    }
}

private val jsKeywordRegex = Regex(
    "\\b(const|let|var|function|return|if|else|for|while|import|export|from|async|await|class|new|try|catch|true|false|null|undefined)\\b"
)
private val htmlTagRegex = Regex("</?[a-zA-Z0-9:-]+|/?>")
private val stringRegex = Regex("(\"[^\"\\n]*\"|'[^'\\n]*'|`[^`\\n]*`)")
private val commentRegex = Regex("//.*$|/\\*.*?\\*/|<!--.*?-->")

private fun highlightCodeLine(
    line: String,
    isHtml: Boolean,
    searchQuery: String
): AnnotatedString {
    return buildAnnotatedString {
        append(line)

        if (isHtml) {
            htmlTagRegex.findAll(line).forEach { match ->
                addStyle(
                    SpanStyle(color = Color(0xFF1565C0), fontWeight = FontWeight.SemiBold),
                    match.range.first,
                    match.range.last + 1
                )
            }
        } else {
            jsKeywordRegex.findAll(line).forEach { match ->
                addStyle(
                    SpanStyle(color = Color(0xFF7B1FA2), fontWeight = FontWeight.SemiBold),
                    match.range.first,
                    match.range.last + 1
                )
            }
        }

        stringRegex.findAll(line).forEach { match ->
            addStyle(
                SpanStyle(color = Color(0xFF2E7D32)),
                match.range.first,
                match.range.last + 1
            )
        }

        commentRegex.findAll(line).forEach { match ->
            addStyle(
                SpanStyle(color = Color(0xFF757575)),
                match.range.first,
                match.range.last + 1
            )
        }

        if (searchQuery.isNotBlank()) {
            val regex = Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE)
            regex.findAll(line).forEach { match ->
                addStyle(
                    SpanStyle(background = Color(0xFFFFEB3B), color = Color.Black),
                    match.range.first,
                    match.range.last + 1
                )
            }
        }
    }
}
