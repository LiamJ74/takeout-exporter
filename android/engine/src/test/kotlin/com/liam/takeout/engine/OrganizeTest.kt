package com.liam.takeout.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OrganizeTest {
    @Test fun year() { assertEquals("2021/a.jpg", destRelPath("Takeout/Google Photos/Album/a.jpg", 1609459200L, Layout.YEAR)) }
    @Test fun year_month() { assertEquals("2021/01/a.jpg", destRelPath("x/a.jpg", 1609459200L, Layout.YEAR_MONTH)) }
    @Test fun no_date() { assertEquals("sans-date/a.jpg", destRelPath("x/a.jpg", null, Layout.YEAR)) }
    @Test fun original_strips_prefix() { assertEquals("Album/a.jpg", destRelPath("Takeout/Google Photos/Album/a.jpg", null, Layout.ORIGINAL)) }
}
