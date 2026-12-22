package com.liam.takeout.google

fun isCreateAccepted(responseHead: String): Boolean =
    responseHead.startsWith(")]}'") &&
        !responseHead.contains("<html", ignoreCase = true) &&
        !responseHead.contains("accounts.google", ignoreCase = true)
