package com.liam.takeout.engine

import java.time.LocalDateTime
import java.time.ZoneOffset

enum class Layout { YEAR, YEAR_MONTH, ORIGINAL }

private val takeoutPrefix = Regex("^Takeout/Google Photos/")

/** Relative destination path. `date` is epoch seconds; year/month are taken in UTC. */
fun destRelPath(srcPath: String, date: Long?, layout: Layout): String {
    if (layout == Layout.ORIGINAL) return takeoutPrefix.replaceFirst(srcPath, "")
    val name = srcPath.substringAfterLast('/')
    if (date == null) return "sans-date/$name"
    val t = LocalDateTime.ofEpochSecond(date, 0, ZoneOffset.UTC)
    return if (layout == Layout.YEAR) "${t.year}/$name"
    else "${t.year}/${t.monthValue.toString().padStart(2, '0')}/$name"
}
