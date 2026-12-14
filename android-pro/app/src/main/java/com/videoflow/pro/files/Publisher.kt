package com.videoflow.pro.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.videoflow.pro.core.Formats
import com.videoflow.pro.data.SaveLocation
import java.io.File

data class Published(val uri: Uri, val name: String, val size: Long, val mime: String, val location: String)

/** Copies finished files to the public folder the user chose and manages them afterwards. */
class Publisher(private val context: Context) {
    private val cr get() = context.contentResolver

    fun relativeDir(loc: SaveLocation) = when (loc) {
        SaveLocation.MOVIES -> Environment.DIRECTORY_MOVIES + "/VideoFlow"
        else -> Environment.DIRECTORY_DOWNLOADS + "/VideoFlow"
    }

    fun publish(src: File, displayName: String, loc: SaveLocation, treeUri: String?): Published {
        val name = Formats.safeFileName(displayName)
        val mime = Formats.mimeOf(name)
        if (loc == SaveLocation.CUSTOM && treeUri != null) {
            val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
            if (tree != null && tree.canWrite()) {
                val doc = tree.createFile(mime, name) ?: throw IllegalStateException("Could not create the file in the chosen folder")
                cr.openOutputStream(doc.uri)!!.use { out -> src.inputStream().use { it.copyTo(out, 1 shl 16) } }
                return Published(doc.uri, doc.name ?: name, src.length(), mime, tree.name ?: "Folder")
            }
            // Folder permission was revoked: fall back to Downloads/VideoFlow.
        }
        val isMedia = mime.startsWith("video/") || mime.startsWith("audio/")
        val rel = relativeDir(if (loc == SaveLocation.CUSTOM || !isMedia) SaveLocation.DOWNLOADS else loc)
        val collection = if (rel.startsWith(Environment.DIRECTORY_MOVIES) && mime.startsWith("video/"))
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else if (rel.startsWith(Environment.DIRECTORY_MOVIES) && mime.startsWith("audio/"))
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(collection, v) ?: throw IllegalStateException("Could not create the file in $rel")
        try {
            cr.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out, 1 shl 16) } }
            v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, v, null, null)
        } catch (e: Exception) {
            try { cr.delete(uri, null, null) } catch (_: Exception) { }
            throw e
        }
        val finalName = queryName(uri) ?: name
        val size = querySize(uri).takeIf { it > 0 } ?: src.length()
        if (size != src.length()) throw IllegalStateException("Saved file size does not match the download")
        return Published(uri, finalName, size, mime, rel)
    }

    fun queryName(uri: Uri): String? = try {
        cr.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) { DocumentFile.fromSingleUri(context, uri)?.name }

    fun querySize(uri: Uri): Long = try {
        cr.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
    } catch (_: Exception) { DocumentFile.fromSingleUri(context, uri)?.length() ?: -1L }

    fun exists(uri: Uri): Boolean = try {
        cr.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) { false }

    /** Rename keeping the extension. Returns the new name or null. */
    fun rename(uri: Uri, newBase: String): String? {
        val old = queryName(uri) ?: return null
        val ext = old.substringAfterLast('.', "")
        val name = Formats.safeFileName(if (ext.isNotEmpty()) "$newBase.$ext" else newBase)
        return try {
            if (DocumentsContract.isDocumentUri(context, uri) && uri.authority != "media") {
                val n = DocumentsContract.renameDocument(cr, uri, name) ?: return null
                DocumentFile.fromSingleUri(context, n)?.name ?: name
            } else {
                val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
                if (cr.update(uri, v, null, null) > 0) queryName(uri) ?: name else null
            }
        } catch (e: Exception) { null }
    }

    fun delete(uri: Uri): Boolean = try {
        if (DocumentsContract.isDocumentUri(context, uri) && uri.authority != "media") DocumentsContract.deleteDocument(cr, uri)
        else cr.delete(uri, null, null) > 0
    } catch (e: Exception) { false }

    /** Intent that opens the folder in the Files app; falls back to the Downloads app. */
    fun folderIntent(location: String?): Intent {
        val rel = location ?: (Environment.DIRECTORY_DOWNLOADS + "/VideoFlow")
        val docId = "primary:" + rel
        val folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun downloadsAppIntent(): Intent = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
