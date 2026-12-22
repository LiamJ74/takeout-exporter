package com.liam.takeout.google

/** Ordered part URLs of the ready Photos export, or empty if none is ready / archive unreadable. */
fun planDownload(manageHtml: String, fetchArchiveHtml: (jobId: String) -> String?): List<String> {
    val ready = decideExportAction(parseManage(manageHtml)) as? ExportAction.Ready ?: return emptyList()
    val info = fetchArchiveHtml(ready.jobId)?.let(::parseArchive) ?: return emptyList()
    return (0 until info.partCount).map { partDownloadUrl(info, it) }
}
