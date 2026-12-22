package com.liam.takeout.app.dest

import kotlin.test.Test
import kotlin.test.assertEquals

class FreshConfigTest {
    @Test fun usesRepoCopyWithPinnedHostKey() {
        val stale = DestConfig("a", DestKind.SFTP, "nas")
        val repo = listOf(stale.copy(hostKey = "SHA256:pinned"))
        assertEquals("SHA256:pinned", freshConfig(repo, stale).hostKey)
    }

    @Test fun fallsBackWhenMissing() {
        val c = DestConfig("a", DestKind.SFTP, "nas")
        assertEquals(c, freshConfig(emptyList(), c))
    }
}
