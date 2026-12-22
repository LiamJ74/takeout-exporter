package com.liam.takeout.app.dest

import com.liam.takeout.engine.Destination
import java.io.InputStream
import java.io.OutputStream

/** Thin seam over a folder tree; relPath is like "2019/a.jpg" (parent dirs created on create). */
interface TreeWriter {
    fun exists(relPath: String): Boolean
    /** Opens a truncating stream; overwrites an existing file at relPath. */
    fun create(relPath: String): OutputStream
    fun delete(relPath: String)
}

/**
 * Writes extracted photos (never the .tgz). A repeated send of the same path OVERWRITES.
 * If the copy throws, the partial file is deleted and the exception propagates, so
 * exists() never reports a half-written photo.
 */
class SafDestination(private val writer: TreeWriter, override val name: String = "local") : Destination {
    override fun exists(relPath: String) = writer.exists(relPath)

    override fun send(relPath: String, source: InputStream, size: Long) {
        try {
            writer.create(relPath).use { source.copyTo(it) }
        } catch (e: Throwable) {
            runCatching { writer.delete(relPath) }
            throw e
        }
    }
}
