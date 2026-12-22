package com.liam.takeout.engine

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class PipelineResult(val sent: Int, val pending: Map<String, List<String>>, val canDeleteParts: Boolean)

private val MEDIA = Regex("\\.(jpe?g|png|gif|heic|heif|webp|tiff?|mp4|mov|m4v|3gp|avi|mkv|dng|raw|cr2|nef|arw)$", RegexOption.IGNORE_CASE)

private fun sha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { s -> val buf = ByteArray(65536); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
    return md.digest().joinToString("") { "%02x".format(it) }
}

fun runPipeline(
    parts: List<File>,
    destinations: List<Destination>,
    layout: Layout,
    store: SentStore,
    tmpDir: File,
    onProgress: (Int) -> Unit = {},
    onPartConsumed: (File) -> Unit = {},
    onDestFailed: (String) -> Unit = {},
    openPart: (File) -> InputStream = { it.inputStream() },
): PipelineResult {
    tmpDir.mkdirs()
    val failed = LinkedHashSet<String>()
    val pending = HashMap<String, MutableList<String>>()
    var sent = 0
    var seq = 0

    fun emit(photoPath: String, file: File, sidecar: Sidecar?) {
        val date = sidecar?.takenTimestamp ?: dateFromFilename(photoPath)
        val relBase = destRelPath(photoPath, date, layout)
        val sha = sha256(file)
        var anySent = false
        for (dest in destinations) {
            if (dest.name in failed) { pending.getOrPut(dest.name) { mutableListOf() } += relBase; continue }
            try {
                var candidate: String
                var already = false
                var n = 0
                while (true) {
                    candidate = if (n == 0) relBase else withSuffix(relBase, n)
                    val ours = store.sentHash(dest.name, candidate)
                    if (ours == sha) { already = true; break }
                    if (ours == null && !dest.exists(candidate)) break
                    n++
                }
                if (already) continue
                file.inputStream().use { dest.send(candidate, it, file.length()) }
                store.recordSent(dest.name, candidate, sha)
                anySent = true
            } catch (e: Exception) {
                if (failed.add(dest.name)) onDestFailed(dest.name)
                pending.getOrPut(dest.name) { mutableListOf() } += relBase
            }
        }
        if (anySent) sent++
        onProgress(sent)
        if (failed.isEmpty()) file.delete() // rule 5: keep temp files once any dest failed
    }

    val pairer = Pairer()
    val buffered = LinkedHashMap<String, File>()

    readParts(parts, { if (failed.isEmpty()) onPartConsumed(it) }, openPart) { path, _, stream ->
        when {
            // A destination failed: drain only (reader requires it), stage nothing -> bounded peak storage.
            failed.isNotEmpty() -> stream.copyTo(java.io.OutputStream.nullOutputStream())
            path.endsWith(".json") -> {
                val sc = parseSidecar(stream.readBytes())
                if (sc != null) pairer.pushJson(path, sc)?.let { p -> buffered.remove(p)?.let { emit(p, it, sc) } }
            }
            MEDIA.containsMatchIn(path) -> {
                val tmp = File(tmpDir, "${seq++}-${path.substringAfterLast('/')}")
                tmp.outputStream().use { stream.copyTo(it) }
                val sc = pairer.pushPhoto(path)
                if (sc != null) emit(path, tmp, sc) else buffered[path] = tmp
            }
            else -> stream.copyTo(java.io.OutputStream.nullOutputStream())
        }
    }
    if (failed.isEmpty()) for ((p, f) in buffered) emit(p, f, null)

    return PipelineResult(sent, pending, failed.isEmpty())
}
