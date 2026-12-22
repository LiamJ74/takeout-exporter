package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CreateResponseTest {
    @Test fun batchexecuteHeadAccepted() =
        assertTrue(isCreateAccepted(")]}'\n[[\"wrb.fr\",\"abc\",null,null,null,[1]]]"))

    @Test fun htmlLoginPageRejected() =
        assertFalse(isCreateAccepted("<html><body>Sign in https://accounts.google.com/ServiceLogin</body></html>"))

    @Test fun emptyRejected() = assertFalse(isCreateAccepted(""))

    @Test fun prefixWithHtmlRejected() =
        assertFalse(isCreateAccepted(")]}'\n<HTML>oops</HTML>"))

    @Test fun prefixWithAccountsGoogleRejected() =
        assertFalse(isCreateAccepted(")]}'\n[[\"redirect\",\"https://ACCOUNTS.GOOGLE.com\"]]"))
}
