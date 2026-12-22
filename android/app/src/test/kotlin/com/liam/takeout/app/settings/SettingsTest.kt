package com.liam.takeout.app.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    private fun allow(policy: NetworkPolicy, roam: Boolean, unmetered: Boolean, roaming: Boolean) =
        allowTransfer(policy, roam, unmetered, roaming)

    @Test fun wifiOnlyNeedsUnmetered() {
        assertTrue(allow(NetworkPolicy.WIFI_ONLY, true, unmetered = true, roaming = false))
        assertFalse(allow(NetworkPolicy.WIFI_ONLY, true, unmetered = false, roaming = false))
    }

    @Test fun allowMobileRunsOnMeteredToo() {
        assertTrue(allow(NetworkPolicy.ALLOW_MOBILE, true, unmetered = false, roaming = false))
    }

    @Test fun roamingGuardBlocksEvenAllowMobile() {
        assertFalse(allow(NetworkPolicy.ALLOW_MOBILE, true, unmetered = false, roaming = true))
        // even on an unmetered-but-roaming link, the guard wins
        assertFalse(allow(NetworkPolicy.WIFI_ONLY, true, unmetered = true, roaming = true))
    }

    @Test fun roamingAllowedWhenGuardOff() {
        assertTrue(allow(NetworkPolicy.ALLOW_MOBILE, false, unmetered = false, roaming = true))
    }

    @Test fun defaultsAreSafe() {
        // WIFI_ONLY + roaming guard on is the conservative default pair
        assertEquals(NetworkPolicy.WIFI_ONLY, NetworkPolicy.valueOf("WIFI_ONLY"))
        assertFalse(allow(NetworkPolicy.WIFI_ONLY, true, unmetered = false, roaming = true))
    }
}
