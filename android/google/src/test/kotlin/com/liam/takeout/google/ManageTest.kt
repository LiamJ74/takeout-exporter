package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real manage pages embed the archive list in an AF_initDataCallback 'ds:1' blob (the GET we make
 * never contains the JS-rendered cards). These fixtures mirror that structure with fake data.
 */
class ManageTest {
    /** One archive entry: a[1]=id, a[5]=expiry date (set once expired), a[7]=products, a[8]=files, a[21]=canceled flag. */
    private fun entry(id: String, product: String = "Google Photos", completed: Boolean = false,
                      canceled: Boolean = false, expired: Boolean = false): String {
        val files = if (completed) """[["takeout-1.tgz",123],["takeout-2.tgz",456]]""" else "null"
        val expDate = if (expired) "\"December 18, 2026\"" else "null"
        val cancel = if (canceled) "1" else "0"
        return """[null,["ac.t.ta","$id","Dec 20","Dec 20","Dec 27",$expDate,900,""" +
            """[["photos","$product","icon"]],$files,100,null,0,null,null,[],null,null,null,5,null,null,$cancel]]"""
    }

    private fun manage(vararg entries: String) =
        """<html><body><script nonce="x">AF_initDataCallback({key: 'ds:1', hash: '1', data:[[""" +
            entries.joinToString(",") + """]], sideChannel: {}});</script></body></html>"""

    @Test fun completedPhotos() {
        val r = parseManage(manage(entry("ab12-cd34", completed = true)))
        assertEquals(listOf(ExportInfo("ab12-cd34", "Google Photos", completed = true, expired = false, bytes = 900, parts = 2)), r)
    }

    @Test fun preparingPhotos() {
        val r = parseManage(manage(entry("ab12", completed = false))).single()
        assertTrue(r.product.contains("Photos"))
        assertEquals(false, r.completed)
        assertEquals(false, r.expired)
    }

    @Test fun canceledIsExpiredUnusable() {
        assertEquals(true, parseManage(manage(entry("ab12", canceled = true))).single().expired)
    }

    @Test fun expired() {
        assertEquals(true, parseManage(manage(entry("ab12", expired = true))).single().expired)
    }

    @Test fun emptyOrNoBlob() {
        assertEquals(emptyList(), parseManage(""))
        assertEquals(emptyList(), parseManage("<html>login page, no ds:1</html>"))
        assertEquals(emptyList(), parseManage(manage())) // signed in, zero archives
    }

    @Test fun nonPhotosProductStillParsed() {
        assertEquals(listOf(ExportInfo("ab12", "Google Drive", completed = true, expired = false, bytes = 900, parts = 2)),
            parseManage(manage(entry("ab12", product = "Google Drive", completed = true))))
    }

    @Test fun manyArchivesStaySeparateAndOrdered() {
        val r = parseManage(manage(
            entry("c0", completed = true),
            entry("c1", completed = true),
            entry("x2", canceled = true),
            entry("e3", expired = true),
        ))
        assertEquals(listOf(
            ExportInfo("c0", "Google Photos", completed = true, expired = false, bytes = 900, parts = 2),
            ExportInfo("c1", "Google Photos", completed = true, expired = false, bytes = 900, parts = 2),
            ExportInfo("x2", "Google Photos", completed = false, expired = true, bytes = 900, parts = 0),
            ExportInfo("e3", "Google Photos", completed = false, expired = true, bytes = 900, parts = 0),
        ), r)
    }

    @Test fun decideReadyOnFirstCompletedAmongManyRealStates() {
        // The reported bug: a completed export must be detected (Ready), never a fresh CreateNew.
        val action = decideExportAction(parseManage(manage(
            entry("x0", canceled = true),
            entry("done", completed = true),
            entry("e9", expired = true),
        )))
        assertEquals(ExportAction.Ready("done", 900, 2), action)
    }
}
