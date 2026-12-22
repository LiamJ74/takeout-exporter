package com.liam.takeout.app.dest

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStream

/** DocumentFile adapter over a SAF tree (verified on-device, see BRINGUP.md). */
class DocumentTreeWriter(private val context: Context, treeUri: Uri) : TreeWriter {
    private val root = requireNotNull(DocumentFile.fromTreeUri(context, treeUri)) { "bad tree uri" }

    private fun find(relPath: String): DocumentFile? =
        relPath.split('/').fold(root as DocumentFile?) { d, s -> d?.findFile(s) }

    override fun exists(relPath: String) = find(relPath)?.isFile == true

    override fun create(relPath: String): OutputStream {
        val parts = relPath.split('/')
        val dir = parts.dropLast(1).fold(root) { d, s ->
            d.findFile(s)?.takeIf { it.isDirectory } ?: requireNotNull(d.createDirectory(s)) { "mkdir $s" }
        }
        val name = parts.last()
        val file = dir.findFile(name)?.takeIf { it.isFile } ?: run {
            val ext = name.substringAfterLast('.', "").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            requireNotNull(dir.createFile(mime, name)) { "create $name" }
        }
        return requireNotNull(context.contentResolver.openOutputStream(file.uri, "wt")) { "open $name" }
    }

    override fun delete(relPath: String) { find(relPath)?.delete() }
}
