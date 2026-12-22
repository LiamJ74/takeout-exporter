package com.liam.takeout.app.google

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionCookieTest {
    @Test fun exactNames() {
        assertTrue(hasSessionCookie("a=b; SID=x"))
        assertTrue(hasSessionCookie("__Secure-1PSID=x; a=b"))
    }
    @Test fun lookalikesRejected() = assertFalse(hasSessionCookie("HSID=1; SSID=2; APISID=3"))
}
