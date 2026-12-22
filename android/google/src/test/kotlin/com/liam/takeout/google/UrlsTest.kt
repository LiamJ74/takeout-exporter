package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertEquals

class UrlsTest {
    @Test fun manage() = assertEquals("https://takeout.google.com/manage?hl=en", manageUrl("en"))
    @Test fun archive() = assertEquals("https://takeout.google.com/manage/archive/JOB?hl=en", archiveUrl("JOB", "en"))
    @Test fun home() = assertEquals("https://takeout.google.com/", takeoutHomeUrl())
}
