package com.liam.takeout.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SentStoreTest {
    @Test fun with_suffix() { assertEquals("2016/a-1.jpg", withSuffix("2016/a.jpg", 1)) }
    @Test fun with_suffix_no_ext() { assertEquals("dir/name-2", withSuffix("dir/name", 2)) }
    @Test fun records_and_reads_hash() { val s = InMemorySentStore(); s.recordSent("local", "a.jpg", "H"); assertEquals("H", s.sentHash("local", "a.jpg")) }
}
