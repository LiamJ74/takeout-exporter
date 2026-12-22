package com.liam.takeout.engine

import java.io.File
import java.io.InputStream

interface Destination {
    val name: String
    fun exists(relPath: String): Boolean
    /** Creates parent dirs, writes [source] fully. */
    fun send(relPath: String, source: InputStream, size: Long)
}

class LocalDestination(private val root: File, override val name: String = "local") : Destination {
    override fun exists(relPath: String) = File(root, relPath).exists()

    override fun send(relPath: String, source: InputStream, size: Long) {
        val f = File(root, relPath)
        f.parentFile?.mkdirs()
        f.outputStream().buffered().use { source.copyTo(it) }
    }
}
