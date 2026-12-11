package com.example.status

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class WhatsAppSource {
    WHATSAPP,
    WHATSAPP_BUSINESS
}

data class StatusMediaItem(
    val documentId: String,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val isVideo: Boolean,
    val isSavedItem: Boolean = false
)

object StatusRepository {

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val WA_STATUS_DOC_ID =
        "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
    private const val WA_LEGACY_STATUS_DOC_ID =
        "primary:WhatsApp/Media/.Statuses"
    private const val W4B_STATUS_DOC_ID =
        "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
    private const val W4B_LEGACY_STATUS_DOC_ID =
        "primary:WhatsApp Business/Media/.Statuses"
    private const val OUTPUT_SUBFOLDER = "WAPowerKit"

    private val sessionSavedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var sessionGrantedTreeUri: Uri? = null

    fun setSessionGrantedUri(uri: Uri?) {
        sessionGrantedTreeUri = uri
    }

    fun isSessionSaved(documentId: String): Boolean = sessionSavedIds.contains(documentId)

    fun markSessionSaved(documentId: String) {
        if (documentId.isNotBlank()) {
            sessionSavedIds.add(documentId)
        }
    }

    fun getSessionSavedIds(): Set<String> = synchronized(sessionSavedIds) { sessionSavedIds.toSet() }

    fun buildOpenStatusFolderIntent(
        context: Context,
        source: WhatsAppSource = WhatsAppSource.WHATSAPP
    ): Intent {
        val initialDocId = when {
            source == WhatsAppSource.WHATSAPP_BUSINESS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                W4B_STATUS_DOC_ID
            source == WhatsAppSource.WHATSAPP_BUSINESS ->
                W4B_LEGACY_STATUS_DOC_ID
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                WA_STATUS_DOC_ID
            else ->
                WA_LEGACY_STATUS_DOC_ID
        }
        val initialUri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, initialDocId)

        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val storageManager =
                context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            storageManager.primaryStorageVolume.createOpenDocumentTreeIntent().apply {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            }
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
        }

        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        return intent
    }

    fun hasValidPersistedPermission(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val targetUri = Uri.parse(uriString)
        val hasPersisted = context.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == targetUri && permission.isReadPermission
        }
        val matchesSession = sessionGrantedTreeUri == targetUri
        if (!hasPersisted && !matchesSession) return false

        // Probe lightweight child query instead of DocumentFile.canRead(), which returns false
        // on some OEMs (Xiaomi/Samsung Android 13-15) for hidden .Statuses dot-folders.
        return try {
            val treeDocId = DocumentsContract.getTreeDocumentId(targetUri)
            val probeUri = DocumentsContract.buildChildDocumentsUriUsingTree(targetUri, treeDocId)
            context.contentResolver.query(
                probeUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { true } ?: (DocumentFile.fromTreeUri(context, targetUri)?.exists() == true)
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            DocumentFile.fromTreeUri(context, targetUri) != null
        }
    }

    suspend fun loadStatuses(
        context: Context,
        treeUri: Uri,
        videosOnly: Boolean
    ): List<StatusMediaItem> = withContext(Dispatchers.IO) {
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        val collectedById = LinkedHashMap<String, StatusMediaItem>()
        val targetFolderIds = resolveStatusFolderDocIds(context, treeUri, rootDocId)

        for (folderDocId in targetFolderIds) {
            queryMediaInFolder(context, treeUri, folderDocId, videosOnly, collectedById)
        }

        // Also check root directly in case user picked a custom folder containing media
        if (!rootDocId.endsWith("/.Statuses", ignoreCase = true) && !rootDocId.endsWith(":.Statuses", ignoreCase = true)) {
            queryMediaInFolder(context, treeUri, rootDocId, videosOnly, collectedById)
        }

        collectedById.values.sortedByDescending { it.lastModified }
    }

    private fun resolveStatusFolderDocIds(
        context: Context,
        treeUri: Uri,
        rootDocId: String
    ): List<String> {
        if (rootDocId.endsWith("/.Statuses", ignoreCase = true) ||
            rootDocId.endsWith(":.Statuses", ignoreCase = true)
        ) {
            return listOf(rootDocId)
        }

        val found = linkedSetOf<String>()

        // 1. Direct probe for common WhatsApp / WA Business parent selections
        // (covers Android/media, com.whatsapp, WhatsApp, Media, or legacy WhatsApp folders
        // even if OEM DocumentsProvider hides dot-folders in child listings).
        val cleanRoot = rootDocId.trimEnd('/')
        val candidateSuffixes = listOf(
            ".Statuses",
            "Media/.Statuses",
            "WhatsApp/Media/.Statuses",
            "WhatsApp Business/Media/.Statuses",
            "com.whatsapp/WhatsApp/Media/.Statuses",
            "com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
            "Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
        )
        for (suffix in candidateSuffixes) {
            val candidateId = if (cleanRoot.endsWith(":")) "$cleanRoot$suffix" else "$cleanRoot/$suffix"
            if (folderIsReadable(context, treeUri, candidateId)) {
                found.add(candidateId)
            }
        }
        if (found.isNotEmpty()) {
            return found.toList()
        }

        // 2. Bounded BFS traversal across WhatsApp-related directories (max depth 4)
        val queue = ArrayDeque<Pair<String, Int>>()
        val visited = mutableSetOf<String>()
        queue.add(rootDocId to 0)
        visited.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        while (queue.isNotEmpty()) {
            val (folderId, depth) = queue.removeFirst()
            if (depth >= 4) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                    while (cursor.moveToNext()) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (mime != DocumentsContract.Document.MIME_TYPE_DIR) continue

                        val lower = name.lowercase()
                        if (lower == ".statuses" || lower == "statuses") {
                            found.add(childId)
                        } else if (shouldTraverseDirectory(lower) && visited.add(childId)) {
                            queue.add(childId to (depth + 1))
                        }
                    }
                }
            } catch (_: Exception) {
                // Skip unreadable child folder cleanly
            }
        }

        return found.toList()
    }

    private fun shouldTraverseDirectory(lowerName: String): Boolean {
        if (lowerName in SKIP_CHAT_MEDIA_DIRS) return false
        return lowerName == "android" ||
            lowerName == "media" ||
            lowerName.contains("whatsapp") ||
            lowerName.contains("w4b")
    }

    private fun folderIsReadable(context: Context, treeUri: Uri, folderDocId: String): Boolean {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        return try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun queryMediaInFolder(
        context: Context,
        treeUri: Uri,
        folderDocId: String,
        videosOnly: Boolean,
        outMap: MutableMap<String, StatusMediaItem>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)
                ?.use { cursor ->
                    val idIdx =
                        cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx =
                        cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx =
                        cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val modifiedIdx =
                        cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        if (name.startsWith(".")) continue

                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                        val lowerName = name.lowercase()
                        val isImage = mime.startsWith("image/") ||
                            lowerName.endsWith(".jpg") ||
                            lowerName.endsWith(".jpeg") ||
                            lowerName.endsWith(".png") ||
                            lowerName.endsWith(".webp") ||
                            lowerName.endsWith(".gif")
                        val isVideo = mime.startsWith("video/") ||
                            lowerName.endsWith(".mp4") ||
                            lowerName.endsWith(".mkv") ||
                            lowerName.endsWith(".3gp") ||
                            lowerName.endsWith(".webm") ||
                            lowerName.endsWith(".mov")

                        if (!isImage && !isVideo) continue
                        if (videosOnly != isVideo) continue

                        val modified = if (modifiedIdx >= 0) cursor.getLong(modifiedIdx) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val resolvedMime = mime.ifBlank {
                            if (isVideo) "video/mp4" else "image/jpeg"
                        }

                        outMap[docId] = StatusMediaItem(
                            documentId = docId,
                            uri = docUri,
                            displayName = name,
                            mimeType = resolvedMime,
                            lastModified = modified,
                            isVideo = isVideo,
                            isSavedItem = false
                        )
                    }
                }
        } catch (_: SecurityException) {
            // Folder permission denied or revoked
        } catch (_: Exception) {
            // Provider error
        }
    }

    private val SKIP_CHAT_MEDIA_DIRS = setOf(
        "whatsapp images",
        "whatsapp video",
        "whatsapp audio",
        "whatsapp documents",
        "whatsapp voice notes",
        "whatsapp animated gifs",
        "whatsapp stickers",
        "whatsapp profile photos",
        "wallpaper",
        "databases",
        "backups",
        ".shared",
        ".thumbs",
        ".trash"
    )

    suspend fun loadSavedStatuses(context: Context): List<StatusMediaItem> =
        withContext(Dispatchers.IO) {
            val savedItems = mutableListOf<StatusMediaItem>()
            savedItems.addAll(querySavedCollection(context, isVideo = false))
            savedItems.addAll(querySavedCollection(context, isVideo = true))
            savedItems.sortByDescending { it.lastModified }
            savedItems
        }

    private fun querySavedCollection(
        context: Context,
        isVideo: Boolean
    ): List<StatusMediaItem> {
        val result = mutableListOf<StatusMediaItem>()
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_ADDED
        )

        val selection: String
        val selectionArgs: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} NOT LIKE ?"
            selectionArgs = arrayOf("%$OUTPUT_SUBFOLDER%", "WAPowerKit_QR_%")
        } else {
            @Suppress("DEPRECATION")
            selection = "${MediaStore.MediaColumns.DATA} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} NOT LIKE ?"
            selectionArgs = arrayOf("%/$OUTPUT_SUBFOLDER/%", "WAPowerKit_QR_%")
        }

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val dateSec = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val itemUri = ContentUris.withAppendedId(collection, id)
                    val resolvedMime = mime.ifBlank {
                        if (isVideo) "video/mp4" else "image/jpeg"
                    }
                    result.add(
                        StatusMediaItem(
                            documentId = "saved_${if (isVideo) "vid" else "img"}_$id",
                            uri = itemUri,
                            displayName = name,
                            mimeType = resolvedMime,
                            lastModified = dateSec * 1000L,
                            isVideo = isVideo,
                            isSavedItem = true
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Ignore provider query error gracefully
        }
        return result
    }

    suspend fun deleteSavedMedia(context: Context, item: StatusMediaItem): Boolean =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.delete(item.uri, null, null) > 0
            } catch (_: Exception) {
                false
            }
        }

    suspend fun saveMediaToGallery(
        context: Context,
        item: StatusMediaItem
    ): Boolean = withContext(Dispatchers.IO) {
        val safeName = sanitizeFileName(item.displayName, item.isVideo)
        val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStoreQ(context, item.uri, item.mimeType, item.isVideo, safeName)
        } else {
            saveLegacyPreQ(context, item.uri, item.mimeType, item.isVideo, safeName)
        }
        if (saved) {
            markSessionSaved(item.documentId)
        }
        saved
    }

    suspend fun saveLocalFileToGallery(
        context: Context,
        file: File,
        mimeType: String,
        isVideo: Boolean,
        customDisplayName: String = file.name
    ): Boolean = withContext(Dispatchers.IO) {
        val fileUri = Uri.fromFile(file)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStoreQ(context, fileUri, mimeType, isVideo, customDisplayName)
        } else {
            saveLegacyPreQ(context, fileUri, mimeType, isVideo, customDisplayName)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStoreQ(
        context: Context,
        sourceUri: Uri,
        mimeType: String,
        isVideo: Boolean,
        fileName: String
    ): Boolean {
        val resolver = context.contentResolver
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativePath = if (isVideo) {
            "${Environment.DIRECTORY_MOVIES}/$OUTPUT_SUBFOLDER"
        } else {
            "${Environment.DIRECTORY_PICTURES}/$OUTPUT_SUBFOLDER"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val destUri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output)
                } ?: return false
            } ?: return false

            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(destUri, values, null, null)
            true
        } catch (_: Exception) {
            resolver.delete(destUri, null, null)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyPreQ(
        context: Context,
        sourceUri: Uri,
        mimeType: String,
        isVideo: Boolean,
        fileName: String
    ): Boolean {
        val dirType = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val baseDir = Environment.getExternalStoragePublicDirectory(dirType)
        val outDir = File(baseDir, OUTPUT_SUBFOLDER).apply {
            if (!exists()) mkdirs()
        }
        val outFile = File(outDir, fileName)
        return try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return false

            MediaScannerConnection.scanFile(
                context,
                arrayOf(outFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun sanitizeFileName(rawName: String, isVideo: Boolean): String {
        val cleaned = rawName.ifBlank {
            val ext = if (isVideo) "mp4" else "jpg"
            "WA_Status_${System.currentTimeMillis()}.$ext"
        }
        return if (cleaned.startsWith("WAPowerKit_")) cleaned else "WAPowerKit_$cleaned"
    }
}
