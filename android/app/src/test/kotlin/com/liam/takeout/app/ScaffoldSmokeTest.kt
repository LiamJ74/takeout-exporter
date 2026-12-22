package com.liam.takeout.app

import kotlin.test.Test
import kotlin.test.assertEquals

class ScaffoldSmokeTest {
    @Test
    fun appIdIsStable() = assertEquals("com.liam.takeout", AppInfo.ID)
}
