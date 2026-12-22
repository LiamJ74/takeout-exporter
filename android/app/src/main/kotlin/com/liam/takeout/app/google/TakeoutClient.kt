package com.liam.takeout.app.google

import com.liam.takeout.google.CreateTokens
import com.liam.takeout.google.ExportAction
import com.liam.takeout.google.archiveUrl
import com.liam.takeout.google.buildCreateRequest
import com.liam.takeout.google.decideExportAction
import com.liam.takeout.google.isCreateAccepted
import com.liam.takeout.google.manageUrl
import com.liam.takeout.google.parseManage
import com.liam.takeout.google.planDownload
import java.io.File

/** Google-specific headers are set here; Cookie + User-Agent are attached by the transport. */
class TakeoutClient(private val http: HttpTransport, private val tokens: () -> CreateTokens) {
    fun currentAction(): ExportAction = decideExportAction(parseManage(http.get(manageUrl(), emptyMap())))

    fun create(): Boolean {
        val spec = buildCreateRequest(tokens())
        // spec.headers already carries X-Same-Domain, Origin, Referer (all from :google)
        return isCreateAccepted(http.post(spec.url, spec.headers, spec.body))
    }

    fun partUrls(): List<String> =
        planDownload(http.get(manageUrl(), emptyMap())) { http.get(archiveUrl(it), emptyMap()) }

    fun downloadPart(url: String, dest: File, range: Long? = null, onBytes: (Long) -> Unit = {}) =
        http.download(url, emptyMap(), dest, range, onBytes)
}
