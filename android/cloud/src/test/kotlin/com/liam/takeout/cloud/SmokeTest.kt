package com.liam.takeout.cloud

import kotlin.test.Test
import kotlin.test.assertNotNull

class SmokeTest {
    @Test
    fun networkDepsResolve() {
        assertNotNull(org.apache.commons.net.ftp.FTPClient())
        assertNotNull(com.jcraft.jsch.JSch())
    }
}
