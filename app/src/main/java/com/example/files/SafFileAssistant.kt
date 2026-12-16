package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

data class IndexedSafItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isImage: Boolean
)

class SafFileAssistant(private val context: Context) {

    fun persistFolderAccess(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
    }

    suspend fun searchFolder(treeUri: Uri?, query: String, maxResults: Int = 15): List<IndexedSafItem> =
        withContext(Dispatchers.IO) {
            if (treeUri == null) return@withContext emptyList()
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val results = mutableListOf<IndexedSafItem>()
            val q = query.trim().lowercase()

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext() && results.size < maxResults) {
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2) ?: "application/octet-stream"
                        val size = cursor.getLong(3)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val matches = q.isBlank() || name.lowercase().contains(q) || mime.lowercase().contains(q)
                        if (matches) {
                            val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                            results.add(
                                IndexedSafItem(
                                    uri = itemUri,
                                    name = name,
                                    mimeType = mime,
                                    sizeBytes = size,
                                    isImage = mime.startsWith("image/")
                                )
                            )
                        }
                    }
                }
            }
            results
        }

    suspend fun summarizeUriOffline(uri: Uri): String = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri) ?: "Document"
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime.startsWith("image/")) {
            val sizeKb = querySizeBytes(uri) / 1024L
            return@withContext "Photo: $displayName (${sizeKb} KB, $mime). Online model ya Home Server par visual summary mil sakta hai."
        }
        val textContent = readTextPreview(uri, maxChars = 4000)
        if (textContent.isBlank()) {
            return@withContext "File: $displayName ($mime). Binary format hai — direct share ke liye ready hai."
        }
        val lines = textContent.lines().map { it.trim() }.filter { it.isNotBlank() }
        val preview = lines.take(4).joinToString(" ")
        "Summary of $displayName (${lines.size} lines): ${preview.take(260)}${if (preview.length > 260) "..." else ""}"
    }

    fun readTextPreview(uri: Uri, maxChars: Int = 3500): String {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val name = queryDisplayName(uri).orEmpty().lowercase()
        val isTextLike = mime.startsWith("text/") ||
            mime.contains("json") ||
            mime.contains("xml") ||
            name.endsWith(".md") || name.endsWith(".txt") ||
            name.endsWith(".py") || name.endsWith(".kt") ||
            name.endsWith(".csv") || name.endsWith(".log")
        if (!isTextLike) return ""

        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    val sb = StringBuilder()
                    var ch = reader.read()
                    while (ch != -1 && sb.length < maxChars) {
                        sb.append(ch.toChar())
                        ch = reader.read()
                    }
                    sb.toString()
                }
            }.orEmpty()
        }.getOrDefault("")
    }

    fun shareUri(uri: Uri, mimeType: String? = null, chooserTitle: String = "Share via"): Boolean {
        val resolvedMime = mimeType ?: context.contentResolver.getType(uri) ?: "*/*"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = resolvedMime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun querySizeBytes(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)
}
