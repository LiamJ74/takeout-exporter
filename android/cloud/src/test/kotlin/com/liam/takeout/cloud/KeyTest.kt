package com.liam.takeout.cloud

import kotlin.test.Test
import kotlin.test.assertEquals

class KeyTest {
    @Test fun keys() {
        assertEquals("a b/f.zip", Storage(folder = "/a b/").key("f.zip"))
        assertEquals("/srv/up/f.zip", Storage(kind = Kind.SFTP, folder = "/srv/up/").key("f.zip"))
        assertEquals("/f.zip", Storage(kind = Kind.FTP, folder = "/").key("f.zip"))
    }
}
