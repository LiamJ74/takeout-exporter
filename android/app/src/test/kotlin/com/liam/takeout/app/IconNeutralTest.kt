package com.liam.takeout.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The app must not present *itself* as Google: the launcher icon and label stay neutral.
 * Policy exception (user-approved): the Google Photos logo may appear *inside* the app to label the
 * data source being exported, paired with an "independent app, not affiliated with Google" disclaimer
 * (string `google_disclaimer`, shown on the Ready screen). That logo is a bundled PNG under res/drawable,
 * deliberately outside this test's XML-text scan.
 */
class IconNeutralTest {
    private val main = File("src/main")

    @Test fun manifestWiresIconAndLabel() {
        val m = File(main, "AndroidManifest.xml").readText()
        assertTrue(m.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(m.contains("android:label=\"@string/app_name\""))
    }

    @Test fun noGoogleBrandInResources() {
        val files = File(main, "res").walkTopDown().filter { it.isFile && it.extension == "xml" && !it.path.contains("/values") }.toList()
        assertTrue(files.any { it.path.contains("mipmap") }, "launcher icon missing")
        val bad = files.filter { f -> Regex("google|gmail|youtube", RegexOption.IGNORE_CASE).containsMatchIn(f.readText()) }
        assertEquals(emptyList(), bad.map { it.path })
    }
}
