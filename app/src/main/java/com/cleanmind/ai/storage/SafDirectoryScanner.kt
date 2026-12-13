package com.cleanmind.ai.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class SafFileEntry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)

data class SafScanResult(
    val rootName: String,
    val rootUri: Uri,
    val totalBytes: Long,
    val totalFiles: Int,
    val topItems: List<SafFileEntry>
)

class SafDirectoryScanner(private val context: Context) {

    suspend fun scanDocumentTree(treeUri: Uri): SafScanResult = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("无法读取所选目录，请重新授权")

        val entries = mutableListOf<SafFileEntry>()
        var totalBytes = 0L
        var totalFiles = 0

        suspend fun computeDirSize(doc: DocumentFile, depth: Int): Long {
            coroutineContext.ensureActive()
            if (depth > 8) return 0L
            var sum = 0L
            for (child in doc.listFiles()) {
                coroutineContext.ensureActive()
                if (child.isDirectory) {
                    sum += computeDirSize(child, depth + 1)
                } else {
                    val len = child.length().coerceAtLeast(0L)
                    sum += len
                    totalFiles++
                }
            }
            return sum
        }

        for (child in root.listFiles()) {
            coroutineContext.ensureActive()
            val size = if (child.isDirectory) {
                computeDirSize(child, 1)
            } else {
                totalFiles++
                child.length().coerceAtLeast(0L)
            }
            totalBytes += size
            entries.add(
                SafFileEntry(
                    uri = child.uri,
                    name = child.name ?: "未命名",
                    isDirectory = child.isDirectory,
                    sizeBytes = size,
                    lastModified = child.lastModified()
                )
            )
        }

        SafScanResult(
            rootName = root.name ?: treeUri.lastPathSegment ?: "已授权目录",
            rootUri = treeUri,
            totalBytes = totalBytes,
            totalFiles = totalFiles,
            topItems = entries.sortedByDescending { it.sizeBytes }
        )
    }

    suspend fun deleteSafEntry(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, uri)
                ?: DocumentFile.fromTreeUri(context, uri)
            doc?.delete() ?: false
        }.getOrDefault(false)
    }
}
