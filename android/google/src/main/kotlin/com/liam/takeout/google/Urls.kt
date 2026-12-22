package com.liam.takeout.google

fun manageUrl(hl: String = "en"): String = "https://takeout.google.com/manage?hl=$hl"
fun archiveUrl(jobId: String, hl: String = "en"): String = "https://takeout.google.com/manage/archive/$jobId?hl=$hl"
fun takeoutHomeUrl(): String = "https://takeout.google.com/"
