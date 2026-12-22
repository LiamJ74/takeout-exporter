package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertEquals

class DecideTest {
    private fun e(id: String, product: String, completed: Boolean, expired: Boolean = false) =
        ExportInfo(id, product, completed, expired)

    @Test fun empty() = assertEquals(ExportAction.CreateNew, decideExportAction(emptyList()))
    @Test fun completed() = assertEquals(ExportAction.Ready("a"), decideExportAction(listOf(e("a", "Photos", true))))
    @Test fun preparing() = assertEquals(ExportAction.Preparing, decideExportAction(listOf(e("a", "Photos", false))))
    @Test fun expired() = assertEquals(ExportAction.CreateNew, decideExportAction(listOf(e("a", "Photos", true, true))))
    @Test fun readyWins() = assertEquals(
        ExportAction.Ready("b"),
        decideExportAction(listOf(e("a", "Photos", false), e("b", "Photos", true))),
    )
    @Test fun otherProductIgnored() = assertEquals(ExportAction.CreateNew, decideExportAction(listOf(e("a", "Drive", true))))
    @Test fun googlePhotosNaming() = assertEquals(ExportAction.Ready("a"), decideExportAction(listOf(e("a", "Google Photos", true))))
}
