package com.liam.takeout.app.dest

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.*

private class TempDirWriter(val root: File) : TreeWriter {
    override fun exists(relPath: String) = File(root, relPath).isFile
    override fun create(relPath: String): OutputStream {
        val f = File(root, relPath); f.parentFile.mkdirs(); return FileOutputStream(f)
    }
    override fun delete(relPath: String) { File(root, relPath).delete() }
}

class SafDestinationTest {
    private val root = createTempDirectory().toFile()
    private val dest = SafDestination(TempDirWriter(root))
    @AfterTest fun clean() { root.deleteRecursively() }

    @Test fun writesExactBytesAndExists() {
        val b = ByteArray(300_000) { it.toByte() }
        assertFalse(dest.exists("2019/a.jpg"))
        dest.send("2019/a.jpg", b.inputStream(), b.size.toLong())
        assertContentEquals(b, File(root, "2019/a.jpg").readBytes())
        assertTrue(dest.exists("2019/a.jpg"))
    }

    @Test fun secondSendOverwrites() {
        dest.send("2019/a.jpg", byteArrayOf(1, 2, 3, 4).inputStream(), 4)
        dest.send("2019/a.jpg", byteArrayOf(9).inputStream(), 1)
        assertContentEquals(byteArrayOf(9), File(root, "2019/a.jpg").readBytes())
    }

    @Test fun failureLeavesNoPartialFile() {
        val bad = object : java.io.InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 10) 1 else throw java.io.IOException("boom")
        }
        assertFailsWith<java.io.IOException> { dest.send("2019/b.jpg", bad, 100) }
        assertFalse(dest.exists("2019/b.jpg"))
    }

    @Test fun handleReleased() {
        dest.send("2019/a.jpg", byteArrayOf(1).inputStream(), 1)
        dest.send("2019/c.jpg", byteArrayOf(2).inputStream(), 1)
        assertTrue(File(root, "2019/a.jpg").delete())
    }
}
