package com.liam.takeout.engine

/** "2016/a.jpg" + 1 -> "2016/a-1.jpg"; no extension: "dir/name" + 2 -> "dir/name-2". */
fun withSuffix(relPath: String, n: Int): String {
    val slash = relPath.lastIndexOf('/')
    val dot = relPath.lastIndexOf('.')
    return if (dot > slash + 1) relPath.substring(0, dot) + "-$n" + relPath.substring(dot)
    else "$relPath-$n"
}

interface SentStore {
    fun sentHash(dest: String, relPath: String): String?
    fun recordSent(dest: String, relPath: String, sha256: String)
}

class InMemorySentStore : SentStore {
    private val map = HashMap<Pair<String, String>, String>()
    override fun sentHash(dest: String, relPath: String) = map[dest to relPath]
    override fun recordSent(dest: String, relPath: String, sha256: String) { map[dest to relPath] = sha256 }
}
