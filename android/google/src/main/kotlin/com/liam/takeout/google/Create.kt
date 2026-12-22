package com.liam.takeout.google

import java.net.URLEncoder

data class CreateTokens(val at: String, val fsid: String, val bl: String)
data class RequestSpec(val url: String, val headers: Map<String, String>, val body: String)

// ponytail: the exact inner-array tail after <splitBytes> is a best-effort reconstruction
// (spike proved the shape on-device, byte-exact string was not persisted). MUST be re-captured
// from a live session and pinned at the :app on-device bring-up.
private const val CREATE_FREQ =
    """[[["U5lrKc","[\"ac.t.st\",[[[\"photos\"]],\"TGZ\",null,5,null,<splitBytes>]]",null,"generic"]]]"""

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

fun buildCreateRequest(tokens: CreateTokens, splitBytes: Long = 2_147_483_648L, reqId: Int = 1): RequestSpec {
    val url = "https://takeout.google.com/_/TakeoutUi/data/batchexecute?rpcids=U5lrKc&source-path=/" +
        "&f.sid=${tokens.fsid}&bl=${tokens.bl}&hl=fr&_reqid=$reqId&rt=c"
    val body = "f.req=${enc(CREATE_FREQ.replace("<splitBytes>", splitBytes.toString()))}&at=${enc(tokens.at)}"
    return RequestSpec(
        url,
        mapOf(
            "X-Same-Domain" to "1",
            "Origin" to "https://takeout.google.com",
            "Referer" to "https://takeout.google.com/",
            "Content-Type" to "application/x-www-form-urlencoded;charset=UTF-8",
        ),
        body,
    )
}
