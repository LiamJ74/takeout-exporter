package com.liam.takeout.engine

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream

fun interface TarEntryHandler {
    /** Appelé pour chaque entrée, dans l'ordre. DOIT lire [stream] entièrement avant de rendre la main. */
    fun handle(path: String, size: Long, stream: InputStream)
}

/** Octets tar d'une entrée : en-tête + données arrondies au bloc de 512. */
private fun tarBlockSize(n: Long) = 512 + (n + 511) / 512 * 512

/** Concatène la sortie décompressée de chaque part, en enregistrant la fin cumulée de chacune. */
private class ConcatGzipStream(private val parts: List<File>, private val openPart: (File) -> InputStream) : InputStream() {
    val partEnds = LongArray(parts.size)
    private var idx = -1
    private var cur: InputStream? = null
    private var total = 0L

    override fun read(): Int {
        val b = ByteArray(1)
        return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff
    }

    override fun read(buf: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            val c = cur ?: run {
                if (++idx >= parts.size) return -1
                GzipCompressorInputStream(BufferedInputStream(openPart(parts[idx]))).also { cur = it }
            }
            val n = c.read(buf, off, len)
            if (n >= 0) { total += n; return n }
            c.close(); cur = null; partEnds[idx] = total
        }
    }

    override fun close() { cur?.close(); cur = null }
}

/**
 * Lit [parts] (dans l'ordre) comme UN tar continu : chaque part est un gzip indépendant dont la sortie
 * décompressée est un morceau du tar global. Appelle [handler] par entrée ; appelle [onPartConsumed] dès
 * qu'une part a été entièrement lue (l'appelant pourra l'effacer).
 */
fun readParts(
    parts: List<File>,
    onPartConsumed: (File) -> Unit = {},
    openPart: (File) -> InputStream = { it.inputStream() },
    handler: TarEntryHandler,
) {
    val src = ConcatGzipStream(parts, openPart)
    var consumed = 0L
    var released = 0
    TarArchiveInputStream(src).use { tar ->
        while (true) {
            val e = tar.nextEntry ?: break
            // partEnds[i] n'est connu qu'une fois la part lue jusqu'au bout (0 = pas encore) : ce n'est le cas
            // qu'après la lecture de l'en-tête suivant, d'où la libération ici (avant le handler) ET après.
            fun release() { while (released < parts.size && src.partEnds[released] in 1..consumed) onPartConsumed(parts[released++]) }
            release()
            if (e.isDirectory) { consumed += 512; continue }
            handler.handle(e.name, e.size, tar)
            consumed += tarBlockSize(e.size)
            release()
        }
    }
    // Les blocs zéro de fin ne sont pas comptés : libère le reste.
    while (released < parts.size) onPartConsumed(parts[released++])
}
