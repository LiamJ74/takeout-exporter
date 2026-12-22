package com.liam.takeout.google

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class ExportInfo(
    val jobId: String, val product: String, val completed: Boolean, val expired: Boolean,
    val bytes: Long = 0, val parts: Int = 0,
)

/**
 * The manage page is a JS-rendered SPA: our GET returns the archive list embedded in an
 * `AF_initDataCallback({key: 'ds:1', ... data:[...]})` bootstrap blob, NOT as rendered <div> cards.
 * We read that blob (the rendered cards never reach a non-JS HTTP client).
 *
 * Field layout, positional, calibrated against a real logged-in manage page (hl=en, 2026-12-22):
 *   archives = data[0]; each archive = entry[1] = a, with
 *     a[1]  = jobId
 *     a[5]  = expiry date string, set once the archive has expired (null while live)
 *     a[7]  = [[productKey, productName, ...], ...]
 *     a[8]  = [download part files], non-empty once the archive is completed/downloadable
 *     a[21] = canceled flag (1 = canceled)
 * ponytail: positional indices into a Google-internal array — re-calibrate if Google changes the
 * format; the fixture test in ManageTest is the tripwire. Absent/unparseable blob => empty list
 * (the UI then treats it as "no export yet", i.e. CreateNew).
 */
fun parseManage(html: String): List<ExportInfo> {
    val archives = ds1(html)?.getOrNull(0) as? JsonArray ?: return emptyList()
    return archives.mapNotNull { node ->
        val a = (node as? JsonArray)?.getOrNull(1) as? JsonArray ?: return@mapNotNull null
        val jobId = a.str(1) ?: return@mapNotNull null
        val product = (a.getOrNull(7) as? JsonArray)
            ?.mapNotNull { (it as? JsonArray)?.str(1) }?.joinToString(", ").orEmpty()
        val parts = (a.getOrNull(8) as? JsonArray)?.size ?: 0
        val completed = parts > 0
        val expired = a.str(5) != null || a.long(21) == 1L // expired, or canceled: both unusable
        ExportInfo(jobId, product, completed, expired, bytes = a.long(6) ?: 0, parts = parts)
    }
}

private val DS1 = Regex("""key:\s*'ds:1'""")

/** Extracts and parses the `data:[...]` array of the ds:1 bootstrap blob, or null if absent. */
private fun ds1(html: String): JsonArray? {
    val k = DS1.find(html)?.range?.first ?: return null
    val d = html.indexOf("data:", k).takeIf { it >= 0 } ?: return null
    val start = html.indexOf('[', d).takeIf { it >= 0 } ?: return null
    val end = matchBracket(html, start) ?: return null
    return runCatching { Json.parseToJsonElement(html.substring(start, end + 1)) as? JsonArray }.getOrNull()
}

/** Index of the ']' closing the '[' at [open], honouring string literals; null if unbalanced. */
private fun matchBracket(s: String, open: Int): Int? {
    var depth = 0; var inStr = false; var esc = false
    for (i in open until s.length) {
        val c = s[i]
        if (inStr) when {
            esc -> esc = false
            c == '\\' -> esc = true
            c == '"' -> inStr = false
        } else when (c) {
            '"' -> inStr = true
            '[' -> depth++
            ']' -> if (--depth == 0) return i
        }
    }
    return null
}

private fun JsonArray.str(i: Int): String? = (getOrNull(i) as? JsonPrimitive)?.contentOrNull
private fun JsonArray.long(i: Int): Long? = (getOrNull(i) as? JsonPrimitive)?.longOrNull
