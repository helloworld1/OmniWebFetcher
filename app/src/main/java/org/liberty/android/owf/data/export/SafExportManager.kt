package org.liberty.android.owf.data.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.liberty.android.owf.data.network.OkHttpResourceFetcher
import org.liberty.android.owf.data.network.ResourceFetcher
import org.liberty.android.owf.domain.model.ExportMode
import org.liberty.android.owf.domain.model.ExportProgress
import org.liberty.android.owf.domain.model.FailedExportItem
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.FilenameSanitizer
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipExportWriter {

    suspend fun writeZipToStream(
        resources: List<WebResource>,
        sourceUrl: String,
        outputStream: OutputStream,
        fetcher: ResourceFetcher,
        tempDir: File? = null,
        onProgress: suspend (ExportProgress) -> Unit = {}
    ): ExportProgress = withContext(Dispatchers.IO) {
        val total = resources.size
        val folderNameGenerators = ResourceType.entries.associateWith { FilenameSanitizer.UniqueNameGenerator() }
        val succeededMappings = mutableListOf<String>()
        val failedItems = mutableListOf<FailedExportItem>()
        var completed = 0
        var succeeded = 0

        onProgress(
            ExportProgress(
                mode = ExportMode.ZIP,
                completed = 0,
                total = total,
                currentFileName = "Preparing ZIP archive…"
            )
        )

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            for (resource in resources) {
                ensureActive()
                val desiredName = FilenameSanitizer.deriveFilename(resource)
                val uniqueName = folderNameGenerators[resource.type]!!.nextUnique(desiredName)
                val entryPath = "${resource.type.folderName}/$uniqueName"

                onProgress(
                    ExportProgress(
                        mode = ExportMode.ZIP,
                        completed = completed,
                        total = total,
                        currentFileName = entryPath
                    )
                )

                val tempFile = File.createTempFile("owf_entry_", ".tmp", tempDir)
                try {
                    fetcher.fetchStream(resource) { input, _, _ ->
                        FileOutputStream(tempFile).use { fos ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                fos.write(buffer, 0, read)
                            }
                        }
                    }

                    // Only create ZIP entry once download succeeded completely
                    zipOut.putNextEntry(ZipEntry(entryPath))
                    FileInputStream(tempFile).use { fis ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = fis.read(buffer)
                            if (read == -1) break
                            zipOut.write(buffer, 0, read)
                        }
                    }
                    zipOut.closeEntry()
                    succeeded++
                    succeededMappings += "$entryPath <- ${resource.url}"
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedItems += FailedExportItem(
                        displayName = uniqueName,
                        url = resource.url,
                        reason = e.message ?: "Download failed"
                    )
                } finally {
                    tempFile.delete()
                    completed++
                }
            }

            // Write manifest.txt summarizing export
            val manifestText = buildString {
                appendLine("OmniWebFetcher Export Manifest")
                appendLine("Source URL: $sourceUrl")
                appendLine("Exported At: ${Instant.now()}")
                appendLine("Total Requested: $total")
                appendLine("Succeeded: $succeeded")
                appendLine("Failed: ${failedItems.size}")
                appendLine()
                appendLine("=== Exported Files ===")
                if (succeededMappings.isEmpty()) {
                    appendLine("(none)")
                } else {
                    succeededMappings.forEach { appendLine(it) }
                }
                if (failedItems.isNotEmpty()) {
                    appendLine()
                    appendLine("=== Failed / Skipped Items ===")
                    failedItems.forEach {
                        appendLine("${it.displayName} (${it.url}): ${it.reason}")
                    }
                }
            }

            zipOut.putNextEntry(ZipEntry("manifest.txt"))
            zipOut.write(manifestText.toByteArray(StandardCharsets.UTF_8))
            zipOut.closeEntry()
            zipOut.finish()
        }

        val finalProgress = ExportProgress(
            mode = ExportMode.ZIP,
            completed = total,
            total = total,
            currentFileName = "Done",
            isFinished = true,
            succeededCount = succeeded,
            failedItems = failedItems,
            summaryMessage = if (failedItems.isEmpty()) {
                "Saved $succeeded item(s) to ZIP archive."
            } else {
                "Saved $succeeded of $total item(s) to ZIP (${failedItems.size} failed)."
            }
        )
        onProgress(finalProgress)
        finalProgress
    }
}

class SafExportManager(
    private val context: Context,
    private val fetcher: ResourceFetcher = OkHttpResourceFetcher()
) {

    suspend fun exportSingle(
        resource: WebResource,
        targetUri: Uri,
        onProgress: suspend (ExportProgress) -> Unit = {}
    ): ExportProgress = withContext(Dispatchers.IO) {
        val fileName = FilenameSanitizer.deriveFilename(resource)
        onProgress(
            ExportProgress(
                mode = ExportMode.SINGLE,
                completed = 0,
                total = 1,
                currentFileName = fileName
            )
        )

        val result = try {
            val out = context.contentResolver.openOutputStream(targetUri)
                ?: throw IOException("Unable to open destination file")
            out.use { stream ->
                fetcher.fetchStream(resource) { input, _, _ ->
                    val buf = ByteArray(8192)
                    while (true) {
                        ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        stream.write(buf, 0, read)
                    }
                    stream.flush()
                }
            }
            ExportProgress(
                mode = ExportMode.SINGLE,
                completed = 1,
                total = 1,
                currentFileName = fileName,
                isFinished = true,
                succeededCount = 1,
                summaryMessage = "Saved $fileName"
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            deleteSafely(targetUri)
            throw e
        } catch (e: Exception) {
            deleteSafely(targetUri)
            ExportProgress(
                mode = ExportMode.SINGLE,
                completed = 1,
                total = 1,
                currentFileName = fileName,
                isFinished = true,
                succeededCount = 0,
                failedItems = listOf(
                    FailedExportItem(fileName, resource.url, e.message ?: "Download failed")
                ),
                summaryMessage = "Failed to save $fileName: ${e.message ?: "Unknown error"}"
            )
        }

        onProgress(result)
        result
    }

    suspend fun exportAllToFolder(
        resources: List<WebResource>,
        treeUri: Uri,
        onProgress: suspend (ExportProgress) -> Unit = {}
    ): ExportProgress = withContext(Dispatchers.IO) {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Cannot access selected folder")

        val total = resources.size
        val nameGenerator = FilenameSanitizer.UniqueNameGenerator()
        val semaphore = Semaphore(4)
        val completedCount = AtomicInteger(0)
        val succeededCount = AtomicInteger(0)
        val failedItems = Collections.synchronizedList(mutableListOf<FailedExportItem>())

        onProgress(
            ExportProgress(
                mode = ExportMode.FOLDER,
                completed = 0,
                total = total,
                currentFileName = "Starting batch download…"
            )
        )

        coroutineScope {
            resources.map { resource ->
                async {
                    semaphore.withPermit {
                        ensureActive()
                        val uniqueName = nameGenerator.nextUnique(FilenameSanitizer.deriveFilename(resource))
                        val mime = resource.effectiveMimeType

                        onProgress(
                            ExportProgress(
                                mode = ExportMode.FOLDER,
                                completed = completedCount.get(),
                                total = total,
                                currentFileName = uniqueName
                            )
                        )

                        var createdDoc: DocumentFile? = null
                        try {
                            val doc = rootDir.createFile(mime, uniqueName)
                                ?: throw IOException("Could not create file $uniqueName")
                            createdDoc = doc

                            val out = context.contentResolver.openOutputStream(doc.uri)
                                ?: throw IOException("Unable to write to $uniqueName")
                            out.use { stream ->
                                fetcher.fetchStream(resource) { input, _, _ ->
                                    val buf = ByteArray(8192)
                                    while (true) {
                                        ensureActive()
                                        val read = input.read(buf)
                                        if (read == -1) break
                                        stream.write(buf, 0, read)
                                    }
                                    stream.flush()
                                }
                            }
                            succeededCount.incrementAndGet()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            deleteDocSafely(createdDoc)
                            throw e
                        } catch (e: Exception) {
                            deleteDocSafely(createdDoc)
                            failedItems += FailedExportItem(
                                displayName = uniqueName,
                                url = resource.url,
                                reason = e.message ?: "Download failed"
                            )
                        } finally {
                            val done = completedCount.incrementAndGet()
                            onProgress(
                                ExportProgress(
                                    mode = ExportMode.FOLDER,
                                    completed = done,
                                    total = total,
                                    currentFileName = uniqueName
                                )
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        val finalSucceeded = succeededCount.get()
        val finalFailed = failedItems.toList()
        val finalProgress = ExportProgress(
            mode = ExportMode.FOLDER,
            completed = total,
            total = total,
            currentFileName = "Done",
            isFinished = true,
            succeededCount = finalSucceeded,
            failedItems = finalFailed,
            summaryMessage = if (finalFailed.isEmpty()) {
                "Saved $finalSucceeded file(s) to selected folder."
            } else {
                "Saved $finalSucceeded of $total file(s) (${finalFailed.size} failed)."
            }
        )
        onProgress(finalProgress)
        finalProgress
    }

    suspend fun exportAllAsZip(
        resources: List<WebResource>,
        sourceUrl: String,
        targetZipUri: Uri,
        onProgress: suspend (ExportProgress) -> Unit = {}
    ): ExportProgress = withContext(Dispatchers.IO) {
        try {
            val out = context.contentResolver.openOutputStream(targetZipUri)
                ?: throw IOException("Unable to open ZIP destination")
            out.use { stream ->
                ZipExportWriter.writeZipToStream(
                    resources = resources,
                    sourceUrl = sourceUrl,
                    outputStream = stream,
                    fetcher = fetcher,
                    tempDir = context.cacheDir,
                    onProgress = onProgress
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            deleteSafely(targetZipUri)
            throw e
        } catch (e: Exception) {
            deleteSafely(targetZipUri)
            val failed = ExportProgress(
                mode = ExportMode.ZIP,
                completed = resources.size,
                total = resources.size,
                currentFileName = "Failed",
                isFinished = true,
                succeededCount = 0,
                failedItems = listOf(FailedExportItem("archive.zip", sourceUrl, e.message ?: "ZIP failed")),
                summaryMessage = "ZIP export failed: ${e.message ?: "Unknown error"}"
            )
            onProgress(failed)
            failed
        }
    }

    private fun deleteSafely(uri: Uri) {
        try {
            DocumentFile.fromSingleUri(context, uri)?.delete()
        } catch (_: Exception) {
        }
    }

    private fun deleteDocSafely(doc: DocumentFile?) {
        try {
            doc?.delete()
        } catch (_: Exception) {
        }
    }
}
