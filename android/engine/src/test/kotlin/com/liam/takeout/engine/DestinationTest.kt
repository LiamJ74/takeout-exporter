package com.liam.takeout.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DestinationTest {
    @Test fun writes_file_and_creates_dirs(@TempDir dir: File) {
        LocalDestination(dir).send("2021/a.jpg", "DATA".byteInputStream(), 4)
        assertEquals("DATA", File(dir, "2021/a.jpg").readText())
    }
    @Test fun exists_reports_presence(@TempDir dir: File) {
        val d = LocalDestination(dir); assertFalse(d.exists("a.jpg"))
        d.send("a.jpg", "x".byteInputStream(), 1); assertTrue(d.exists("a.jpg"))
    }
}
