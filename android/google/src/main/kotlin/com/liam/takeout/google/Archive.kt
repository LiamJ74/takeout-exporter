package com.liam.takeout.google

data class ArchiveInfo(val jobId: String, val userId: String, val partCount: Int)

private val DOWNLOAD = Regex("""takeout/download\?j=([0-9a-f-]+)&i=(\d+)&user=(\d+)""")

fun parseArchive(html: String): ArchiveInfo? {
    val ms = DOWNLOAD.findAll(html).toList()
    if (ms.isEmpty()) return null
    val last = ms.last().groupValues
    return ArchiveInfo(last[1], last[3], ms.maxOf { it.groupValues[2].toInt() } + 1)
}

fun partDownloadUrl(info: ArchiveInfo, index: Int): String =
    "https://takeout.google.com/takeout/download?j=${info.jobId}&user=${info.userId}&i=$index"
